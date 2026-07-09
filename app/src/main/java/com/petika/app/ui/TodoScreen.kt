package com.petika.app.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.petika.app.data.SettingsStore
import com.petika.app.data.TodoItem
import com.petika.app.data.TodoRepo
import kotlinx.coroutines.launch

@Composable
fun TodoScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val items by TodoRepo.items.collectAsState()

    var newText by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<TodoItem?>(null) }

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) TodoRepo.load(context)
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text("TODO", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))

        if (vaultUriStr == null) {
            Card {
                Text(
                    "Your TODO list is saved as todo.json in your vault folder. " +
                        "Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newText,
                onValueChange = { newText = it },
                label = { Text("New task") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val text = newText.trim()
                    if (text.isNotEmpty()) {
                        scope.launch {
                            TodoRepo.update(context) { it + TodoItem(text = text) }
                        }
                        newText = ""
                    }
                },
                enabled = newText.isNotBlank()
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add")
            }
        }
        Spacer(Modifier.height(8.dp))

        if (items.isEmpty()) {
            Text(
                "Nothing here yet — add your first task above.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val doneCount = items.count { it.done }
        if (doneCount > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    scope.launch { TodoRepo.update(context) { list -> list.filter { !it.done } } }
                }) { Text("Clear completed ($doneCount)") }
            }
        }

        val sorted = items.sortedBy { it.done }
        LazyColumn {
            items(sorted.size, key = { sorted[it].id }) { i ->
                val item = sorted[i]
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = item.done,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    TodoRepo.update(context) { list ->
                                        list.map {
                                            if (it.id == item.id) it.copy(done = checked) else it
                                        }
                                    }
                                }
                            }
                        )
                        Text(
                            item.text,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { editing = item },
                            textDecoration =
                                if (item.done) TextDecoration.LineThrough else null,
                            color =
                                if (item.done) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(onClick = {
                            scope.launch {
                                TodoRepo.update(context) { list ->
                                    list.filter { it.id != item.id }
                                }
                            }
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

    editing?.let { item ->
        var text by remember(item.id) { mutableStateOf(item.text) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit task") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            TodoRepo.update(context) { list ->
                                list.map {
                                    if (it.id == item.id) it.copy(text = text.trim()) else it
                                }
                            }
                        }
                        editing = null
                    },
                    enabled = text.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}
