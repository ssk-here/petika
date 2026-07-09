package com.petika.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.petika.app.data.Expense
import com.petika.app.data.ExpensesRepo
import com.petika.app.data.SettingsStore
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ExpensesScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()
    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val currencyCode by store.currencyCode.collectAsState(initial = com.petika.app.data.Currencies.DEFAULT_CODE)
    val currency = com.petika.app.data.Currencies.symbolFor(currencyCode)

    var month by remember { mutableStateOf(YearMonth.now()) }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Expense?>(null) }

    val monthsState by ExpensesRepo.months.collectAsState()
    val expenses = monthsState[ExpensesRepo.key(month)] ?: emptyList()

    LaunchedEffect(month, vaultUriStr) {
        if (vaultUriStr != null) ExpensesRepo.loadMonth(context, month)
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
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

        // Month shortcuts for the displayed year — tap any past month to open it.
        val nowYm = YearMonth.now()
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (m in 1..12) {
                val ym = YearMonth.of(month.year, m)
                FilterChip(
                    selected = ym == month,
                    enabled = ym <= nowYm,
                    onClick = { month = ym },
                    label = { Text(ym.format(DateTimeFormatter.ofPattern("MMM"))) }
                )
            }
        }

        if (vaultUriStr == null) {
            Card {
                Text(
                    "Expenses are saved per month (e.g. ${ExpensesRepo.fileFor(month)}) in the " +
                        "Vault's Expenses folder. Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        val total = expenses.sumOf { it.amount }
        Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Total spent", modifier = Modifier.weight(1f))
                Text(
                    currency + String.format(Locale.US, "%,.2f", total),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Add expense")
        }
        Spacer(Modifier.height(8.dp))

        if (expenses.isEmpty()) {
            Text(
                "No expenses recorded for this month.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val sorted = expenses.sortedByDescending { it.day }
        LazyColumn {
            items(sorted.size, key = { sorted[it].id }) { i ->
                val e = sorted[i]
                Card(
                    onClick = { editing = e },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${e.day}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                currency + String.format(Locale.US, "%,.2f", e.amount),
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (e.note.isNotBlank()) {
                                Text(
                                    e.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = {
                            scope.launch { ExpensesRepo.remove(context, month, e.id) }
                        }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddExpenseDialog(
            defaultDay = if (month == YearMonth.now()) LocalDate.now().dayOfMonth else 1,
            maxDay = month.lengthOfMonth(),
            onConfirm = { day, amount, note ->
                scope.launch {
                    ExpensesRepo.add(context, month, Expense(day = day, amount = amount, note = note))
                }
                showAdd = false
            },
            onDismiss = { showAdd = false }
        )
    }

    editing?.let { target ->
        AddExpenseDialog(
            defaultDay = target.day,
            maxDay = month.lengthOfMonth(),
            title = "Edit expense",
            confirmLabel = "Save",
            initialAmount = target.amount,
            initialNote = target.note,
            onConfirm = { day, amount, note ->
                scope.launch {
                    ExpensesRepo.edit(context, month, target.copy(day = day, amount = amount, note = note))
                }
                editing = null
            },
            onDismiss = { editing = null }
        )
    }
}

@Composable
fun AddExpenseDialog(
    defaultDay: Int,
    maxDay: Int,
    title: String = "Add expense",
    confirmLabel: String = "Add",
    initialAmount: Double? = null,
    initialNote: String = "",
    onConfirm: (day: Int, amount: Double, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember {
        mutableStateOf(initialAmount?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() } ?: "")
    }
    var note by remember { mutableStateOf(initialNote) }
    var dayText by remember { mutableStateOf(defaultDay.toString()) }

    val amount = amountText.toDoubleOrNull()
    val day = dayText.toIntOrNull()
    val valid = amount != null && amount > 0 && day != null && day in 1..maxDay

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { new ->
                        if (new.count { it == '.' } <= 1 &&
                            new.all { it.isDigit() || it == '.' }
                        ) amountText = new
                    },
                    label = { Text("Amount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("What was it for?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = dayText,
                    onValueChange = { new ->
                        if (new.length <= 2 && new.all { it.isDigit() }) dayText = new
                    },
                    label = { Text("Day of month") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.width(140.dp)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(day!!, amount!!, note.trim()) },
                enabled = valid
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
