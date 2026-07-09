package com.petika.app.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.petika.app.R
import com.petika.app.data.AutoLock
import com.petika.app.data.BackupManager
import com.petika.app.data.BackupNudge
import com.petika.app.data.Currencies
import com.petika.app.data.FirstDayOfWeek
import com.petika.app.data.Section
import com.petika.app.data.SettingsStore
import com.petika.app.data.ThemeMode
import com.petika.app.data.TimeFormatPref
import com.petika.app.reminders.ReminderControl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    var showReorder by remember { mutableStateOf(false) }
    if (showReorder) {
        ReorderSectionsScreen(onBack = { showReorder = false })
        return
    }

    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ---- Appearance ----
        SettingGroup(stringResource(R.string.settings_appearance)) {
            val mode by store.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            Text(stringResource(R.string.theme_title), style = MaterialTheme.typography.labelLarge)
            RadioRow(stringResource(R.string.theme_system), mode == ThemeMode.SYSTEM) {
                scope.launch { store.setThemeMode(ThemeMode.SYSTEM) }
            }
            RadioRow(stringResource(R.string.theme_light), mode == ThemeMode.LIGHT) {
                scope.launch { store.setThemeMode(ThemeMode.LIGHT) }
            }
            RadioRow(stringResource(R.string.theme_dark), mode == ThemeMode.DARK) {
                scope.launch { store.setThemeMode(ThemeMode.DARK) }
            }
        }

        // ---- Language ----
        SettingGroup(stringResource(R.string.settings_language)) {
            val current = LocaleManager.current()
            LocaleManager.SUPPORTED.forEach { tag ->
                RadioRow(languageLabel(tag), current == tag) { LocaleManager.apply(tag) }
            }
        }

        // ---- Notifications ----
        SettingGroup(stringResource(R.string.settings_notifications)) {
            val enabled by store.notificationsEnabled.collectAsState(initial = true)
            var systemOn by remember {
                mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
            }
            val permLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { systemOn = NotificationManagerCompat.from(context).areNotificationsEnabled() }

            SwitchRow(
                title = stringResource(R.string.notifications_enabled),
                subtitle = if (enabled && !systemOn)
                    stringResource(R.string.notifications_blocked_system)
                else stringResource(R.string.notifications_enabled_sub),
                checked = enabled
            ) { on ->
                scope.launch {
                    store.setNotificationsEnabled(on)
                    if (on) {
                        if (Build.VERSION.SDK_INT >= 33 && !systemOn) {
                            permLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        ReminderControl.reArmAll(context)
                    } else {
                        ReminderControl.cancelAll(context)
                    }
                }
            }
            if (enabled && !systemOn) {
                OutlinedButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                }) { Text(stringResource(R.string.notifications_blocked_system)) }
            }
        }

        // ---- Security ----
        SettingGroup(stringResource(R.string.settings_security)) {
            val autoLock by store.autoLock.collectAsState(initial = AutoLock.IMMEDIATE)
            Text(stringResource(R.string.security_autolock), style = MaterialTheme.typography.labelLarge)
            RadioRow(stringResource(R.string.autolock_immediate), autoLock == AutoLock.IMMEDIATE) {
                scope.launch { store.setAutoLock(AutoLock.IMMEDIATE) }
            }
            RadioRow(stringResource(R.string.autolock_1min), autoLock == AutoLock.AFTER_1_MIN) {
                scope.launch { store.setAutoLock(AutoLock.AFTER_1_MIN) }
            }
            Text(
                "Fingerprint and password change live in the Secure section (they need it unlocked).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---- Vault ----
        SettingGroup(stringResource(R.string.settings_vault)) {
            var path by remember { mutableStateOf("…") }
            LaunchedEffect(Unit) { path = BackupManager.prettyVaultPath(context) }
            Text(stringResource(R.string.vault_location), style = MaterialTheme.typography.labelLarge)
            Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)

            var confirmChange by remember { mutableStateOf(false) }
            val pickTree = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    scope.launch {
                        val old = store.vaultUri.first()
                        // Same folder → no-op (B-5c).
                        if (old == uri.toString()) return@launch
                        ReminderControl.cancelAll(context)
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                        old?.let {
                            runCatching {
                                context.contentResolver.releasePersistableUriPermission(
                                    android.net.Uri.parse(it),
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                )
                            }
                        }
                        store.setVaultUri(uri.toString())
                        // MainScreen's vault-change effect re-runs bootstrap, reload, and re-arm.
                    }
                }
            }
            OutlinedButton(onClick = { confirmChange = true }) {
                Text(stringResource(R.string.vault_change_folder))
            }
            if (confirmChange) {
                AlertDialog(
                    onDismissRequest = { confirmChange = false },
                    title = { Text(stringResource(R.string.vault_change_folder)) },
                    text = {
                        Text(
                            "Your data stays in the current folder. Petika will start fresh in the " +
                                "new folder — it does not move or copy anything."
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { confirmChange = false; pickTree.launch(null) }) {
                            Text(stringResource(R.string.action_ok))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmChange = false }) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                )
            }
        }

        // ---- Backup ----
        SettingGroup(stringResource(R.string.settings_backup)) {
            val nudge by store.backupNudge.collectAsState(initial = BackupNudge.MONTHLY)
            var last by remember { mutableStateOf(context.getString(R.string.backup_never)) }
            LaunchedEffect(Unit) {
                last = BackupManager.listBackups(context).firstOrNull()
                    ?.let { BackupManager.parseBackupDate(it.first) ?: it.first }
                    ?: context.getString(R.string.backup_never)
            }
            Row {
                Text(stringResource(R.string.backup_last) + ": ", style = MaterialTheme.typography.bodyMedium)
                Text(last, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.backup_nudge_title), style = MaterialTheme.typography.labelLarge)
            RadioRow(stringResource(R.string.backup_nudge_monthly), nudge == BackupNudge.MONTHLY) {
                scope.launch { store.setBackupNudge(BackupNudge.MONTHLY) }
            }
            RadioRow(stringResource(R.string.backup_nudge_never), nudge == BackupNudge.NEVER) {
                scope.launch { store.setBackupNudge(BackupNudge.NEVER) }
            }
        }

        // ---- Regional ----
        SettingGroup(stringResource(R.string.settings_regional)) {
            val firstDay by store.firstDayOfWeek.collectAsState(initial = FirstDayOfWeek.SYSTEM)
            val timeFmt by store.timeFormat.collectAsState(initial = TimeFormatPref.SYSTEM)
            val currencyCode by store.currencyCode.collectAsState(initial = Currencies.DEFAULT_CODE)

            Text(stringResource(R.string.regional_first_day), style = MaterialTheme.typography.labelLarge)
            RadioRow(stringResource(R.string.opt_system), firstDay == FirstDayOfWeek.SYSTEM) {
                scope.launch { store.setFirstDayOfWeek(FirstDayOfWeek.SYSTEM) }
            }
            RadioRow(stringResource(R.string.day_sunday), firstDay == FirstDayOfWeek.SUNDAY) {
                scope.launch { store.setFirstDayOfWeek(FirstDayOfWeek.SUNDAY) }
            }
            RadioRow(stringResource(R.string.day_monday), firstDay == FirstDayOfWeek.MONDAY) {
                scope.launch { store.setFirstDayOfWeek(FirstDayOfWeek.MONDAY) }
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.regional_time_format), style = MaterialTheme.typography.labelLarge)
            RadioRow(stringResource(R.string.opt_system), timeFmt == TimeFormatPref.SYSTEM) {
                scope.launch { store.setTimeFormat(TimeFormatPref.SYSTEM) }
            }
            RadioRow(stringResource(R.string.time_12h), timeFmt == TimeFormatPref.H12) {
                scope.launch { store.setTimeFormat(TimeFormatPref.H12) }
            }
            RadioRow(stringResource(R.string.time_24h), timeFmt == TimeFormatPref.H24) {
                scope.launch { store.setTimeFormat(TimeFormatPref.H24) }
            }
            Spacer(Modifier.height(6.dp))
            CurrencyDropdown(currencyCode) { scope.launch { store.setCurrencyCode(it) } }
        }

        // ---- Layout / reorder ----
        SettingGroup("Layout") {
            OutlinedButton(onClick = { showReorder = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.reorder_sections))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyDropdown(selectedCode: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = Currencies.labelFor(selectedCode),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.regional_currency)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Currencies.TOP.forEach { c ->
                DropdownMenuItem(
                    text = { Text(Currencies.labelFor(c.code)) },
                    onClick = { onSelect(c.code); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun SettingGroup(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun languageLabel(tag: String): String = when (tag) {
    "system" -> "System default"
    "en" -> "English"
    "te" -> "తెలుగు"
    "kn" -> "ಕನ್ನಡ"
    "sa" -> "संस्कृतम्"
    "hi" -> "हिन्दी"
    else -> tag
}

/**
 * Reorder screen (A-4): move sections up/down. Home stays first; Settings + About
 * stay last (greyed, no controls). Persists on every change (A-4 save-immediately).
 * Uses up/down buttons — also exposed as accessibility custom actions so it isn't
 * drag-only (A-4 a11y requirement).
 */
@Composable
private fun ReorderSectionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val stored by store.sectionOrder.collectAsState(initial = emptyList())
    val resolved = Section.resolveOrder(stored)
    var middle by remember(resolved) {
        mutableStateOf(resolved.filter { it in Section.REORDERABLE })
    }

    fun persist(newMiddle: List<String>) {
        middle = newMiddle
        scope.launch {
            store.setSectionOrder(buildList {
                add(Section.PINNED_FIRST); addAll(newMiddle); addAll(Section.PINNED_LAST)
            })
        }
    }
    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in middle.indices) return
        persist(middle.toMutableList().also { it.add(target, it.removeAt(index)) })
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.reorder_sections), style = MaterialTheme.typography.titleLarge)
        }
        Text(
            stringResource(R.string.reorder_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp)
        )
        PinnedRow(Section.PINNED_FIRST)
        LazyColumn(Modifier.weight(1f)) {
            items(middle.size) { i ->
                val id = middle[i]
                val up = stringResource(R.string.move_up)
                val down = stringResource(R.string.move_down)
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(up) { move(i, -1); true },
                                CustomAccessibilityAction(down) { move(i, +1); true }
                            )
                        }
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(reorderLabel(id), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        IconButton(onClick = { move(i, -1) }, enabled = i > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = up)
                        }
                        IconButton(onClick = { move(i, +1) }, enabled = i < middle.size - 1) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = down)
                        }
                    }
                }
            }
        }
        Section.PINNED_LAST.forEach { PinnedRow(it) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { persist(Section.REORDERABLE) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.reset_to_default)) }
    }
}

@Composable
private fun PinnedRow(id: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            reorderLabel(id) + "  (fixed)",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun reorderLabel(id: String): String = stringResource(
    when (id) {
        "home" -> R.string.nav_home
        "memories" -> R.string.nav_memories
        "calendar" -> R.string.nav_calendar
        "reminders" -> R.string.nav_reminders
        "todo" -> R.string.nav_todo
        "expenses" -> R.string.nav_expenses
        "links" -> R.string.nav_links
        "notes" -> R.string.nav_notes
        "health" -> R.string.nav_health
        "diary" -> R.string.nav_diary
        "vault" -> R.string.nav_vault
        "secure" -> R.string.nav_secure
        "zip" -> R.string.nav_zip
        "settings" -> R.string.nav_settings
        else -> R.string.nav_about
    }
)
