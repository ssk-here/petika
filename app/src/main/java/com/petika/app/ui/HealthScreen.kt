package com.petika.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.petika.app.data.HealthEntry
import com.petika.app.data.HealthRepo
import com.petika.app.data.SettingsStore
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun HealthScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val entries by HealthRepo.entries.collectAsState()

    val today = LocalDate.now().toString()
    var weightText by rememberSaveable { mutableStateOf("") }
    var stepsText by rememberSaveable { mutableStateOf("") }
    var exercise by rememberSaveable { mutableStateOf("") }
    var prefilled by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) {
            HealthRepo.load(context)
            if (!prefilled) {
                HealthRepo.entries.value[today]?.let { e ->
                    weightText = e.weightKg?.toString() ?: ""
                    stepsText = e.steps?.toString() ?: ""
                    exercise = e.exercise
                }
                prefilled = true
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("Health", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))

        if (vaultUriStr == null) {
            Card {
                Text(
                    "Health entries are saved as health.json in your vault folder. " +
                        "Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Today", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { new ->
                            if (new.count { it == '.' } <= 1 &&
                                new.all { it.isDigit() || it == '.' }
                            ) weightText = new
                        },
                        label = { Text("Weight (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = stepsText,
                        onValueChange = { new ->
                            if (new.length <= 6 && new.all { it.isDigit() }) stepsText = new
                        },
                        label = { Text("Steps") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = exercise,
                    onValueChange = { exercise = it },
                    label = { Text("Exercise (e.g. 30 min walk)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            HealthRepo.setEntry(
                                context, today,
                                HealthEntry(
                                    weightKg = weightText.toDoubleOrNull(),
                                    steps = stepsText.toIntOrNull(),
                                    exercise = exercise.trim()
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save today") }
            }
        }
        Spacer(Modifier.height(12.dp))

        val history = entries.entries.sortedByDescending { it.key }
        val weights = history.mapNotNull { it.value.weightKg }
        if (weights.size >= 2) {
            val diff = weights.first() - weights[1]
            Text(
                "Latest weight: ${weights.first()} kg (" +
                    (if (diff >= 0) "+%.1f".format(diff) else "%.1f".format(diff)) +
                    " since previous entry)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
        }

        Text("History", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        if (history.isEmpty()) {
            Text(
                "No entries yet — save your first one above.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn {
            items(history.size, key = { history[it].key }) { i ->
                val (date, e) = history[i]
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Row(Modifier.padding(12.dp)) {
                        Text(
                            date,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Column {
                            e.weightKg?.let { Text("${it} kg", style = MaterialTheme.typography.bodySmall) }
                            e.steps?.let { Text("$it steps", style = MaterialTheme.typography.bodySmall) }
                            if (e.exercise.isNotBlank()) {
                                Text(e.exercise, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
