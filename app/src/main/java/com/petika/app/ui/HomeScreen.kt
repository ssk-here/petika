package com.petika.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Alarm
import com.petika.app.R
import com.petika.app.data.CalendarRepo
import com.petika.app.data.DayEntry
import com.petika.app.data.DiaryRepo
import com.petika.app.data.Expense
import com.petika.app.data.ExpensesRepo
import com.petika.app.data.MemoriesRepo
import com.petika.app.data.NotesRepo
import com.petika.app.data.RemindersRepo
import com.petika.app.data.RemindersState
import com.petika.app.data.SettingsStore
import com.petika.app.data.TodoItem
import com.petika.app.data.TodoRepo
import com.petika.app.reminders.DashboardLogic
import com.petika.app.ui.theme.brandGradient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Stable section IDs (see Section enum).
private const val NAV_MEMORIES = "memories"
private const val NAV_TODO = "todo"
private const val NAV_VAULT = "vault"

@Composable
fun HomeScreen(onNavigate: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val calendarNotes by CalendarRepo.notes.collectAsState()
    val remState by RemindersRepo.state.collectAsState()
    val todos by TodoRepo.items.collectAsState()
    val allMemories by MemoriesRepo.memories.collectAsState()

    var showExpense by remember { mutableStateOf(false) }
    var showTodo by remember { mutableStateOf(false) }
    var showDiary by remember { mutableStateOf(false) }
    var showVoice by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    val expenseMonths by ExpensesRepo.months.collectAsState()
    val monthTotal = expenseMonths[ExpensesRepo.key(YearMonth.now())]?.sumOf { it.amount } ?: 0.0
    val currencyCode by store.currencyCode.collectAsState(initial = com.petika.app.data.Currencies.DEFAULT_CODE)
    val currency = com.petika.app.data.Currencies.symbolFor(currencyCode)

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) {
            CalendarRepo.load(context)
            RemindersRepo.load(context)
            TodoRepo.load(context)
            MemoriesRepo.load(context)
            NotesRepo.load(context)
            ExpensesRepo.loadMonth(context, YearMonth.now())
        }
    }
    // Tick every 30s so the "next reminder" countdown stays fresh — but only while
    // the screen is actually shown; the loop suspends when backgrounded (P3-5).
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(30_000)
                now = System.currentTimeMillis()
            }
        }
    }

    val today = LocalDate.now()
    val todayNotes = calendarNotes[today.format(DateTimeFormatter.ofPattern("MM-dd"))]
        ?: emptyList()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ---- hero ----
        Box(
            Modifier
                .fillMaxWidth()
                .background(brandGradient(), MaterialTheme.shapes.extraLarge)
        ) {
            Row(
                Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        greeting(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Text(
                        "Petika",
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White
                    )
                    Text(
                        "Own Your Digital Life",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
                Box(
                    Modifier
                        .size(64.dp)
                        .background(Color.White.copy(alpha = 0.92f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painterResource(R.drawable.ic_nest),
                        contentDescription = null,
                        modifier = Modifier.size(54.dp)
                    )
                }
            }
        }

        if (vaultUriStr == null) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "Welcome! Everything in Petika lives in one folder on your phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { onNavigate(NAV_VAULT) }) { Text("Set up the vault") }
                }
            }
        }

        // ---- today ----
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.WbSunny,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Today", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(10.dp))
                if (todayNotes.isEmpty()) {
                    Text(
                        "No events today — enjoy the calm.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    todayNotes.forEachIndexed { i, note ->
                        if (i > 0) Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier
                                    .padding(top = 7.dp)
                                    .size(7.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(note.title, style = MaterialTheme.typography.titleSmall)
                                if (note.summary.isNotBlank()) {
                                    Text(
                                        note.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- stats: next reminder + this month's spend ----
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val next = DashboardLogic.nextReminder(remState, calendarNotes, now)
            StatCard(
                icon = Icons.Filled.Alarm,
                title = "Next reminder",
                value = next?.let { DashboardLogic.formatCountdown(it.first - now) } ?: "None set",
                caption = next?.second ?: "All quiet",
                modifier = Modifier.weight(1f)
            )
            StatCard(
                icon = Icons.Filled.Payments,
                title = "This month",
                value = currency + String.format(Locale.US, "%,.0f", monthTotal),
                caption = YearMonth.now().format(DateTimeFormatter.ofPattern("MMMM")) + " spend",
                modifier = Modifier.weight(1f)
            )
        }

        // ---- today's tasks ----
        val openTodos = todos.filter { !it.done }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigate(NAV_TODO) }
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Checklist,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Tasks", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    if (openTodos.size > 3) {
                        Text(
                            "+${openTodos.size - 3} more",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (openTodos.isEmpty()) {
                    Text(
                        "Nothing pending — all done 🎉",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    openTodos.take(3).forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = false,
                                onCheckedChange = {
                                    scope.launch {
                                        TodoRepo.update(context) { list ->
                                            list.map {
                                                if (it.id == item.id) it.copy(done = true) else it
                                            }
                                        }
                                    }
                                }
                            )
                            Text(
                                item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // ---- recent memories ----
        val recent = allMemories.sortedByDescending { it.date }.take(3)
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigate(NAV_MEMORIES) }
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Recent memories", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                if (recent.isEmpty()) {
                    Text(
                        "Capture your first life moment in Memories.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    recent.forEachIndexed { i, m ->
                        if (i > 0) Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                runCatching {
                                    LocalDate.parse(m.date)
                                        .format(DateTimeFormatter.ofPattern("d MMM"))
                                }.getOrDefault(m.date),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(56.dp)
                            )
                            Text(
                                m.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // ---- quick capture ----
        Text("Quick capture", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile(
                icon = Icons.Filled.Payments,
                label = "Expense",
                enabled = vaultUriStr != null,
                modifier = Modifier.weight(1f)
            ) { showExpense = true }
            QuickTile(
                icon = Icons.Filled.Checklist,
                label = "TODO",
                enabled = vaultUriStr != null,
                modifier = Modifier.weight(1f)
            ) { showTodo = true }
            QuickTile(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                label = "Diary",
                enabled = vaultUriStr != null,
                modifier = Modifier.weight(1f)
            ) { showDiary = true }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile(
                icon = Icons.Filled.Mic,
                label = "Voice",
                enabled = vaultUriStr != null,
                modifier = Modifier.weight(1f)
            ) { showVoice = true }
            QuickTile(
                icon = Icons.Filled.Favorite,
                label = "Memory",
                enabled = vaultUriStr != null,
                modifier = Modifier.weight(1f)
            ) { onNavigate(NAV_MEMORIES) }
            QuickTile(
                icon = Icons.Filled.Folder,
                label = "Docs",
                enabled = vaultUriStr != null,
                modifier = Modifier.weight(1f)
            ) { onNavigate(NAV_VAULT) }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showVoice) {
        VoiceRecorderDialog(
            onSaved = { file ->
                showVoice = false
                scope.launch { NotesRepo.addVoiceCapture(context, file) }
            },
            onDismiss = { showVoice = false }
        )
    }

    if (showExpense) {
        AddExpenseDialog(
            defaultDay = today.dayOfMonth,
            maxDay = today.lengthOfMonth(),
            onConfirm = { day, amount, note ->
                scope.launch {
                    ExpensesRepo.add(
                        context, YearMonth.now(),
                        Expense(day = day, amount = amount, note = note)
                    )
                }
                showExpense = false
            },
            onDismiss = { showExpense = false }
        )
    }

    if (showTodo) {
        QuickTextDialog(
            title = "Quick TODO",
            label = "Task",
            onConfirm = { text ->
                scope.launch { TodoRepo.update(context) { it + TodoItem(text = text) } }
                showTodo = false
            },
            onDismiss = { showTodo = false }
        )
    }

    if (showDiary) {
        QuickTextDialog(
            title = "Diary — today",
            label = "How was your day?",
            multiline = true,
            onConfirm = { text ->
                scope.launch {
                    DiaryRepo.load(context)
                    val existing = DiaryRepo.entries.value[today.toString()]
                    val combined =
                        if (existing.isNullOrBlank()) text else existing + "\n" + text
                    DiaryRepo.setEntry(context, today.toString(), combined)
                }
                showDiary = false
            },
            onDismiss = { showDiary = false }
        )
    }
}

private fun greeting(): String {
    val hour = LocalTime.now().hour
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}

@Composable
private fun StatCard(
    icon: ImageVector,
    title: String,
    value: String,
    caption: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(
            alpha = if (enabled) 1f else 0.45f
        ),
        modifier = modifier
            .height(96.dp)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun QuickTextDialog(
    title: String,
    label: String,
    multiline: Boolean = false,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = !multiline,
                minLines = if (multiline) 3 else 1,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
