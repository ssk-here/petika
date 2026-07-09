package com.petika.app.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.petika.app.data.DiaryRepo
import com.petika.app.data.SettingsStore
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val MONTH_HEADER = DateTimeFormatter.ofPattern("MMMM yyyy")
private val DAY_SHOW = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")

@Composable
fun DiaryScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val entries by DiaryRepo.entries.collectAsState()

    val today = LocalDate.now().toString()
    var todayText by rememberSaveable { mutableStateOf("") }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var editingDate by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) {
            DiaryRepo.load(context)
            if (!prefilled) {
                todayText = DiaryRepo.entries.value[today] ?: ""
                prefilled = true
            }
        }
    }

    val q = query.trim().lowercase()
    val filtered = entries.entries
        .filter { q.isEmpty() || it.value.lowercase().contains(q) || it.key.contains(q) }
        .sortedByDescending { it.key }
    // Newest month first; within each month newest day first.
    val grouped = filtered.groupBy { it.key.substring(0, 7) }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                "Diary",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (vaultUriStr == null) {
            item {
                Card {
                    Text(
                        "Diary entries are saved as diary.json in your vault folder. " +
                            "Set up the Vault tab first.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = todayText,
                            onValueChange = { todayText = it },
                            label = { Text("How was your day?") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    DiaryRepo.setEntry(context, today, todayText.trim())
                                    Toast.makeText(context, "Saved ✓", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Save") }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search all entries") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (filtered.isEmpty()) {
                item {
                    Text(
                        if (entries.isEmpty()) "Your entries will appear here, month by month."
                        else "Nothing matches \"$query\".",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            grouped.forEach { (monthKey, monthEntries) ->
                item(key = "header-$monthKey") {
                    Text(
                        runCatching {
                            YearMonth.parse(monthKey).format(MONTH_HEADER)
                        }.getOrDefault(monthKey),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                items(monthEntries.size, key = { monthEntries[it].key }) { i ->
                    val (date, text) = monthEntries[i]
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .clickable { editingDate = date }
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                runCatching {
                                    LocalDate.parse(date).format(DAY_SHOW)
                                }.getOrDefault(date) + (if (date == today) "  ·  today" else ""),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    editingDate?.let { date ->
        var text by remember(date) { mutableStateOf(entries[date] ?: "") }
        AlertDialog(
            onDismissRequest = { editingDate = null },
            title = {
                Text(
                    runCatching { LocalDate.parse(date).format(DAY_SHOW) }.getOrDefault(date)
                )
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Entry") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        DiaryRepo.setEntry(context, date, text.trim())
                        if (date == today) todayText = text.trim()
                        Toast.makeText(context, "Saved ✓", Toast.LENGTH_SHORT).show()
                    }
                    editingDate = null
                }) { Text("Save") }
            },
            dismissButton = {
                androidx.compose.foundation.layout.Row {
                    TextButton(onClick = {
                        scope.launch {
                            DiaryRepo.setEntry(context, date, "")
                            if (date == today) todayText = ""
                        }
                        editingDate = null
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { editingDate = null }) { Text("Cancel") }
                }
            }
        )
    }
}
