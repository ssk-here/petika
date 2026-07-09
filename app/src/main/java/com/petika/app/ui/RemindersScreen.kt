package com.petika.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.petika.app.data.IntervalState
import com.petika.app.data.Reminder
import com.petika.app.data.RemindersRepo
import com.petika.app.data.SettingsStore
import com.petika.app.data.Suite
import com.petika.app.reminders.ReminderScheduler
import com.petika.app.ui.theme.IconBadge
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val TIME_STORE = DateTimeFormatter.ofPattern("HH:mm")
private val TIME_SHOW = DateTimeFormatter.ofPattern("h:mm a")

@Composable
fun RemindersScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val remState by RemindersRepo.state.collectAsState()
    val intervalEnabled = remState.interval.enabled
    val savedMinutes = remState.interval.minutes
    val masterOn by store.notificationsEnabled.collectAsState(initial = true)

    var minutesText by rememberSaveable { mutableStateOf("") }
    var exactAllowed by remember { mutableStateOf(ReminderScheduler.canScheduleExact(context)) }
    var editingSuiteId by rememberSaveable { mutableStateOf<String?>(null) }
    var showNewSuite by remember { mutableStateOf(false) }

    // Notification permission is requested here, in context (P1-7), the first time
    // the user turns a reminder on — not blindly at cold start.
    var notifsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { notifsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled() }
    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !notifsEnabled) {
            notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(savedMinutes) {
        if (minutesText.isEmpty()) minutesText = savedMinutes.toString()
    }
    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) RemindersRepo.load(context)
    }

    fun rescheduleIfActive(suite: Suite) {
        if (suite.id in RemindersRepo.state.value.activeSuiteIds) {
            ReminderScheduler.cancelSuite(context, suite.id)
            ReminderScheduler.scheduleSuite(context, suite)
        }
    }

    val editingSuite = remState.suites.find { it.id == editingSuiteId }
    BackHandler(enabled = editingSuite != null) { editingSuiteId = null }

    if (editingSuite != null) {
        SuiteEditor(
            suite = editingSuite,
            isActive = editingSuite.id in remState.activeSuiteIds,
            onBack = { editingSuiteId = null },
            onToggleActive = { active ->
                scope.launch {
                    RemindersRepo.update(context) { st ->
                        st.copy(
                            activeSuiteIds =
                                if (active) st.activeSuiteIds + editingSuite.id
                                else st.activeSuiteIds - editingSuite.id
                        )
                    }
                    if (active) ReminderScheduler.scheduleSuite(context, editingSuite)
                    else ReminderScheduler.cancelSuite(context, editingSuite.id)
                }
            },
            onAddReminder = { time, label ->
                scope.launch {
                    val next = RemindersRepo.update(context) { st ->
                        st.copy(suites = st.suites.map { s ->
                            if (s.id == editingSuite.id)
                                s.copy(
                                    reminders = (s.reminders + Reminder(time, label))
                                        .sortedBy { it.time }
                                )
                            else s
                        })
                    }
                    next.suites.find { it.id == editingSuite.id }?.let { rescheduleIfActive(it) }
                }
            },
            onDeleteReminder = { reminder ->
                scope.launch {
                    val next = RemindersRepo.update(context) { st ->
                        st.copy(suites = st.suites.map { s ->
                            if (s.id == editingSuite.id)
                                s.copy(reminders = s.reminders - reminder)
                            else s
                        })
                    }
                    next.suites.find { it.id == editingSuite.id }?.let { rescheduleIfActive(it) }
                }
            },
            onRename = { name ->
                scope.launch {
                    RemindersRepo.update(context) { st ->
                        st.copy(suites = st.suites.map { s ->
                            if (s.id == editingSuite.id) s.copy(name = name) else s
                        })
                    }
                }
            },
            onDeleteSuite = {
                scope.launch {
                    ReminderScheduler.cancelSuite(context, editingSuite.id)
                    RemindersRepo.update(context) { st ->
                        st.copy(
                            suites = st.suites.filter { it.id != editingSuite.id },
                            activeSuiteIds = st.activeSuiteIds - editingSuite.id
                        )
                    }
                    editingSuiteId = null
                }
            }
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Reminders", style = MaterialTheme.typography.headlineMedium)

        // Priority banner (B-3e): master switch off takes precedence over OS-permission state.
        if (!masterOn) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Notifications are turned off in Settings. Suites and the interval " +
                            "reminder are paused until you turn them back on.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        scope.launch {
                            store.setNotificationsEnabled(true)
                            com.petika.app.reminders.ReminderControl.reArmAll(context)
                        }
                    }) { Text("Turn on notifications") }
                }
            }
        }

        if (masterOn && !exactAllowed && Build.VERSION.SDK_INT >= 31) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "For reminders to ring exactly on time, allow \"Alarms & reminders\" for Petika.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                        exactAllowed = ReminderScheduler.canScheduleExact(context)
                    }) { Text("Open settings") }
                }
            }
        }

        if (masterOn && !notifsEnabled) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Notifications are off — reminders won't alert you.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        )
                    }) { Text("Turn on notifications") }
                }
            }
        }

        // ------ Every X minutes ------
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Every X minutes", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "One tap: a notification every X minutes until you stop it.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = minutesText,
                        onValueChange = { new ->
                            if (new.length <= 4 && new.all { it.isDigit() }) minutesText = new
                        },
                        label = { Text("Minutes") },
                        enabled = !intervalEnabled,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.width(120.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    if (intervalEnabled) {
                        Column {
                            Text(
                                "Running: every $savedMinutes min",
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (!exactAllowed) {
                                Text(
                                    "≈ approximate timing (exact alarms off)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                val minutes = minutesText.toIntOrNull() ?: 0
                Button(
                    onClick = {
                        exactAllowed = ReminderScheduler.canScheduleExact(context)
                        if (!intervalEnabled) ensureNotifPermission()
                        scope.launch {
                            if (intervalEnabled) {
                                ReminderScheduler.cancelInterval(context)
                                RemindersRepo.update(context) {
                                    it.copy(interval = it.interval.copy(enabled = false))
                                }
                            } else {
                                val next = ReminderScheduler.scheduleInterval(context, minutes)
                                RemindersRepo.update(context) {
                                    it.copy(interval = IntervalState(true, minutes, next))
                                }
                            }
                        }
                    },
                    enabled = (intervalEnabled || minutes >= 1) && vaultUriStr != null && masterOn,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (intervalEnabled) "Stop" else "Start")
                }
            }
        }

        // ------ Suites ------
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Reminder suites",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { showNewSuite = true }, enabled = vaultUriStr != null) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("New suite")
            }
        }

        if (vaultUriStr == null) {
            Card {
                Text(
                    "Suites are saved as reminders.json in your vault folder. " +
                        "Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else if (remState.suites.isEmpty()) {
            Text(
                "A suite is a named set of reminders (e.g. \"Sunday routine\" with 7 times). " +
                    "Flip it on and every time in it rings daily until you flip it off.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        remState.suites.forEach { suite ->
            val active = suite.id in remState.activeSuiteIds
            Card(
                Modifier
                    .fillMaxWidth()
                    .clickable { editingSuiteId = suite.id }
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(
                        Icons.Filled.Alarm,
                        container = if (active) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            suite.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val nextText = if (active) {
                            ReminderScheduler.nextOccurrence(suite)?.let { (dt, label) ->
                                "next: " + dt.toLocalTime().format(TIME_SHOW) + " — " + label
                            } ?: "no times yet"
                        } else {
                            "${suite.reminders.size} reminder(s) — tap to edit"
                        }
                        Text(
                            nextText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (active && !exactAllowed) {
                            Text(
                                "≈ approximate timing (exact alarms off)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = active,
                        enabled = masterOn,
                        onCheckedChange = { on ->
                            exactAllowed = ReminderScheduler.canScheduleExact(context)
                            if (on) ensureNotifPermission()
                            scope.launch {
                                RemindersRepo.update(context) { st ->
                                    st.copy(
                                        activeSuiteIds =
                                            if (on) st.activeSuiteIds + suite.id
                                            else st.activeSuiteIds - suite.id
                                    )
                                }
                                if (on) ReminderScheduler.scheduleSuite(context, suite)
                                else ReminderScheduler.cancelSuite(context, suite.id)
                            }
                        }
                    )
                }
            }
        }
    }

    if (showNewSuite) {
        SuiteNameDialog(
            title = "New suite",
            initial = "",
            onConfirm = { name ->
                scope.launch {
                    val suite = Suite(name = name)
                    RemindersRepo.update(context) { st ->
                        st.copy(suites = st.suites + suite)
                    }
                    editingSuiteId = suite.id
                }
                showNewSuite = false
            },
            onDismiss = { showNewSuite = false }
        )
    }
}

@Composable
private fun SuiteEditor(
    suite: Suite,
    isActive: Boolean,
    onBack: () -> Unit,
    onToggleActive: (Boolean) -> Unit,
    onAddReminder: (time: String, label: String) -> Unit,
    onDeleteReminder: (Reminder) -> Unit,
    onRename: (String) -> Unit,
    onDeleteSuite: () -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                suite.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showRename = true }) {
                Icon(Icons.Filled.Edit, contentDescription = "Rename")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isActive) "Active — rings daily until turned off" else "Inactive",
                    modifier = Modifier.weight(1f),
                    color = if (isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Switch(checked = isActive, onCheckedChange = onToggleActive)
            }
        }

        Text("Reminders in this suite", style = MaterialTheme.typography.titleMedium)

        if (suite.reminders.isEmpty()) {
            Text(
                "No reminders yet — add your first one.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        suite.reminders.sortedBy { it.time }.forEach { r ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        runCatching { LocalTime.parse(r.time).format(TIME_SHOW) }
                            .getOrDefault(r.time),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.width(96.dp)
                    )
                    Text(
                        r.label,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = { onDeleteReminder(r) }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Add reminder")
        }

        TextButton(
            onClick = { showDelete = true },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Delete this suite", color = MaterialTheme.colorScheme.error)
        }
    }

    if (showAdd) {
        AddReminderDialog(
            onConfirm = { time, label ->
                onAddReminder(time, label)
                showAdd = false
            },
            onDismiss = { showAdd = false }
        )
    }

    if (showRename) {
        SuiteNameDialog(
            title = "Rename suite",
            initial = suite.name,
            onConfirm = { onRename(it); showRename = false },
            onDismiss = { showRename = false }
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete \"${suite.name}\"?") },
            text = { Text("All its reminders will be removed.") },
            confirmButton = {
                TextButton(onClick = { showDelete = false; onDeleteSuite() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddReminderDialog(
    onConfirm: (time: String, label: String) -> Unit,
    onDismiss: () -> Unit
) {
    val timeState = rememberTimePickerState(is24Hour = false)
    var label by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add reminder") },
        text = {
            Column {
                TimePicker(state = timeState)
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("What is it about?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val time = LocalTime.of(timeState.hour, timeState.minute).format(TIME_STORE)
                onConfirm(time, label.trim().ifBlank { "Reminder" })
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SuiteNameDialog(
    title: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Suite name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank()
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
