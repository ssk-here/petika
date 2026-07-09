package com.petika.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petika.app.data.CalendarRepo
import com.petika.app.data.DayEntry
import com.petika.app.data.FirstDayOfWeek
import com.petika.app.data.SettingsStore
import com.petika.app.reminders.ReminderScheduler
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val DAY_KEY = DateTimeFormatter.ofPattern("MM-dd")
private val REMINDER_SHOW = DateTimeFormatter.ofPattern("h:mm a")

/** The 29-Feb storage key to fold onto this date (28-Feb in a non-leap year), else null. */
private fun leapCarryKey(date: LocalDate): String? =
    if (date.monthValue == 2 && date.dayOfMonth == 28 && !date.isLeapYear) "02-29" else null

@Composable
fun CalendarScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val allNotes by CalendarRepo.notes.collectAsState()
    val firstDayPref by store.firstDayOfWeek.collectAsState(initial = FirstDayOfWeek.SYSTEM)
    val weekStart: DayOfWeek = when (firstDayPref) {
        FirstDayOfWeek.SUNDAY -> DayOfWeek.SUNDAY
        FirstDayOfWeek.MONDAY -> DayOfWeek.MONDAY
        else -> WeekFields.of(Locale.getDefault()).firstDayOfWeek
    }
    val headerDays = (0..6).map {
        weekStart.plus(it.toLong()).getDisplayName(JavaTextStyle.SHORT, Locale.getDefault())
    }

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) CalendarRepo.load(context)
    }

    var month by remember { mutableStateOf(YearMonth.now()) }
    var viewingDay by remember { mutableStateOf<LocalDate?>(null) }
    // -1 = adding a new note; >= 0 = editing that index of [editingKey]'s note list
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    // Which storage key the editor writes to (a day's own key, or "02-29" for a leap carry-over).
    var editingKey by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { month = month.minusMonths(1) }) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous month")
            }
            Text(
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 8.dp)
            )
            IconButton(onClick = { month = month.plusMonths(1) }) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "Next month")
            }
        }

        Row(Modifier.fillMaxWidth()) {
            headerDays.forEach { d ->
                Text(
                    d,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(4.dp))

        val firstOfMonth = month.atDay(1)
        // Days from the chosen week-start to the 1st of the month.
        val leadingBlanks = (firstOfMonth.dayOfWeek.value - weekStart.value + 7) % 7
        val daysInMonth = month.lengthOfMonth()
        val rows = (leadingBlanks + daysInMonth + 6) / 7
        val today = LocalDate.now()

        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val dayNum = r * 7 + c - leadingBlanks + 1
                    Box(
                        Modifier
                            .weight(1f)
                            .height(76.dp)
                            .padding(2.dp)
                    ) {
                        if (dayNum in 1..daysInMonth) {
                            val date = month.atDay(dayNum)
                            // In a non-leap year 29-Feb notes have no cell of their own —
                            // surface them on 28-Feb so they never vanish (P2-6).
                            val leapExtra = leapCarryKey(date)?.let { allNotes[it] } ?: emptyList()
                            DayCell(
                                dayNumber = dayNum,
                                notes = (allNotes[date.format(DAY_KEY)] ?: emptyList()) + leapExtra,
                                isToday = date == today,
                                onClick = { viewingDay = date }
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (vaultUriStr == null) {
            Card {
                Text(
                    "Calendar notes are saved as calendar.json in your vault folder. " +
                        "Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Text(
                "Tap a date to see or add notes. Notes repeat every year — " +
                    "a birthday saved on 12 July shows up on 12 July of any year.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }

    val day = viewingDay
    if (day != null && vaultUriStr != null) {
        val primaryKey = day.format(DAY_KEY)
        val leapKey = leapCarryKey(day)
        val primaryNotes = allNotes[primaryKey] ?: emptyList()
        val leapNotes = leapKey?.let { allNotes[it] } ?: emptyList()

        fun reschedule() =
            ReminderScheduler.scheduleCalendar(context, CalendarRepo.notes.value)

        val editIdx = editingIndex
        val editKey = editingKey
        if (editIdx == null || editKey == null) {
            DayNotesDialog(
                day = day,
                notes = primaryNotes,
                leapNotes = leapNotes,
                onAdd = { editingKey = primaryKey; editingIndex = -1 },
                onEdit = { idx -> editingKey = primaryKey; editingIndex = idx },
                onDelete = { idx ->
                    scope.launch {
                        CalendarRepo.setDay(context, primaryKey, primaryNotes.filterIndexed { i, _ -> i != idx })
                        reschedule()
                    }
                },
                onEditLeap = { idx -> editingKey = leapKey; editingIndex = idx },
                onDeleteLeap = { idx ->
                    scope.launch {
                        leapKey?.let {
                            CalendarRepo.setDay(context, it, leapNotes.filterIndexed { i, _ -> i != idx })
                        }
                        reschedule()
                    }
                },
                onDismiss = { viewingDay = null }
            )
        } else {
            val targetNotes = if (editKey == leapKey) leapNotes else primaryNotes
            NoteEditDialog(
                day = day,
                existing = targetNotes.getOrNull(editIdx),
                onSave = { entry ->
                    scope.launch {
                        val updated =
                            if (editIdx >= 0 && editIdx < targetNotes.size)
                                targetNotes.mapIndexed { i, e -> if (i == editIdx) entry else e }
                            else targetNotes + entry
                        CalendarRepo.setDay(context, editKey, updated)
                        reschedule()
                    }
                    editingIndex = null; editingKey = null
                },
                onDismiss = { editingIndex = null; editingKey = null }
            )
        }
    }
}

@Composable
private fun DayCell(
    dayNumber: Int,
    notes: List<DayEntry>,
    isToday: Boolean,
    onClick: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(
                if (notes.isNotEmpty())
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                else androidx.compose.ui.graphics.Color.Transparent,
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .padding(top = 2.dp)
                .height(24.dp)
                .background(
                    if (isToday) MaterialTheme.colorScheme.primary
                    else androidx.compose.ui.graphics.Color.Transparent,
                    RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 7.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Text(
                dayNumber.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    isToday -> MaterialTheme.colorScheme.onPrimary
                    notes.isNotEmpty() -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
        }
        notes.firstOrNull()?.let { first ->
            Text(
                first.title,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (notes.size > 1) {
            Text(
                "+${notes.size - 1}",
                fontSize = 8.sp,
                lineHeight = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DayNotesDialog(
    day: LocalDate,
    notes: List<DayEntry>,
    leapNotes: List<DayEntry> = emptyList(),
    onAdd: () -> Unit,
    onEdit: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onEditLeap: (Int) -> Unit = {},
    onDeleteLeap: (Int) -> Unit = {},
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(day.format(DateTimeFormatter.ofPattern("d MMMM")) + " — every year") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (notes.isEmpty() && leapNotes.isEmpty()) {
                    Text(
                        "No notes for this day yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                notes.forEachIndexed { idx, note ->
                    NoteRow(note, marker = null, onEdit = { onEdit(idx) }, onDelete = { onDelete(idx) })
                }
                if (leapNotes.isNotEmpty()) {
                    Text(
                        "29 February notes (shown here in non-leap years)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                    )
                    leapNotes.forEachIndexed { idx, note ->
                        NoteRow(note, marker = "29 Feb", onEdit = { onEditLeap(idx) }, onDelete = { onDeleteLeap(idx) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onAdd) { Text("＋ Add note") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun NoteRow(
    note: DayEntry,
    marker: String?,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onEdit() }
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (marker != null) {
                        Text(
                            marker,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        note.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                note.reminder?.let { r ->
                    val shown = runCatching {
                        LocalTime.parse(r).format(REMINDER_SHOW)
                    }.getOrDefault(r)
                    Text(
                        "⏰ $shown every year",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (note.summary.isNotBlank()) {
                    Text(
                        note.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteEditDialog(
    day: LocalDate,
    existing: DayEntry?,
    onSave: (DayEntry) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var summary by remember { mutableStateOf(existing?.summary ?: "") }
    var reminder by remember { mutableStateOf(existing?.reminder) }
    var showTimePicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                (if (existing == null) "New note — " else "Edit note — ") +
                    day.format(DateTimeFormatter.ofPattern("d MMMM"))
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 30) title = it },
                    label = { Text("Title") },
                    supportingText = { Text("${title.length}/30 — shown in the calendar") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = summary,
                    onValueChange = { if (it.length <= 500) summary = it },
                    label = { Text("Summary") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { showTimePicker = true }) {
                        val label = reminder?.let { r ->
                            "⏰ " + runCatching {
                                LocalTime.parse(r).format(REMINDER_SHOW)
                            }.getOrDefault(r)
                        } ?: "Add reminder"
                        Text(label)
                    }
                    if (reminder != null) {
                        TextButton(onClick = { reminder = null }) { Text("Clear") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(DayEntry(title.trim(), summary.trim(), reminder)) },
                enabled = title.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showTimePicker) {
        val initial = reminder?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val timeState = rememberTimePickerState(
            initialHour = initial?.hour ?: 9,
            initialMinute = initial?.minute ?: 0,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Reminder time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    reminder = LocalTime.of(timeState.hour, timeState.minute)
                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                    showTimePicker = false
                }) { Text("Set") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }
}
