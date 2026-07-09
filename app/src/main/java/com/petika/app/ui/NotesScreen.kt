package com.petika.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.petika.app.data.Note
import com.petika.app.data.NotesRepo
import com.petika.app.data.SettingsStore
import com.petika.app.data.VaultJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private fun noteColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }
        .getOrDefault(Color(0xFFFFF9C4))

@Composable
fun NotesScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val notes by NotesRepo.notes.collectAsState()

    var query by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) NotesRepo.load(context)
    }

    val editingNote = notes.find { it.id == editingId }
    BackHandler(enabled = creating || editingNote != null) {
        creating = false
        editingId = null
    }

    if (creating || editingNote != null) {
        NoteEditor(
            existing = editingNote,
            onSave = { title, body, color, voiceFile, voiceName ->
                val note = editingNote?.copy(
                    title = title, body = body, color = color,
                    updated = LocalDate.now().toString(),
                    voiceFile = voiceFile, voiceName = voiceName
                ) ?: Note(
                    title = title, body = body, color = color,
                    voiceFile = voiceFile, voiceName = voiceName
                )
                scope.launch {
                    val result = NotesRepo.save(context, note)
                    if (result.isFailure) {
                        android.widget.Toast.makeText(
                            context, context.getString(com.petika.app.R.string.note_too_large),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    } else {
                        creating = false
                        editingId = null
                    }
                }
            },
            onDelete = {
                editingNote?.let { note ->
                    scope.launch { NotesRepo.delete(context, note) }
                }
                creating = false
                editingId = null
            },
            onBack = { creating = false; editingId = null }
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search notes") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { creating = true }, enabled = vaultUriStr != null) {
                Icon(Icons.Filled.Add, contentDescription = "New note")
            }
        }
        Spacer(Modifier.height(8.dp))

        if (vaultUriStr == null) {
            Card {
                Text(
                    "Notes are saved as notes.json in your vault folder. " +
                        "Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        val q = query.trim().lowercase(java.util.Locale.ROOT)
        val filtered =
            if (q.isEmpty()) notes
            else notes.filter {
                it.title.lowercase(java.util.Locale.ROOT).contains(q) ||
                    it.body.lowercase(java.util.Locale.ROOT).contains(q)
            }

        if (filtered.isEmpty()) {
            Text(
                if (notes.isEmpty()) "No notes yet — tap ＋ to write your first one."
                else "Nothing matches \"$query\".",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyColumn {
            items(filtered.size, key = { filtered[it].id }) { i ->
                val note = filtered[i]
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(noteColor(note.color), RoundedCornerShape(12.dp))
                        .clickable { editingId = note.id }
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            note.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color(0xFF333333),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (note.body.isNotBlank()) {
                            Text(
                                note.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF555555),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            note.updated,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF888888)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteEditor(
    existing: Note?,
    onSave: (title: String, body: String, color: String, voiceFile: String?, voiceName: String) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var body by remember { mutableStateOf(existing?.body ?: "") }
    var color by remember { mutableStateOf(existing?.color ?: NotesRepo.COLORS.first()) }
    var voiceFile by remember { mutableStateOf(existing?.voiceFile) }
    var voiceName by remember { mutableStateOf(existing?.voiceName ?: "Voice note") }
    var voiceUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var showRecorder by remember { mutableStateOf(false) }
    var renamingVoice by remember { mutableStateOf(false) }

    LaunchedEffect(voiceFile) {
        voiceUri = voiceFile?.let { voiceFileUri(context, it) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(noteColor(color))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color(0xFF333333))
            }
            Text(
                if (existing == null) "New note" else "Edit note",
                style = MaterialTheme.typography.titleLarge,
                color = Color(0xFF333333),
                modifier = Modifier.weight(1f)
            )
            if (existing != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NotesRepo.COLORS.forEach { c ->
                Box(
                    Modifier
                        .size(32.dp)
                        .background(noteColor(c), CircleShape)
                        .border(
                            width = if (c == color) 3.dp else 1.dp,
                            color = if (c == color) Color(0xFF333333) else Color(0xFFBBBBBB),
                            shape = CircleShape
                        )
                        .clickable { color = c }
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            label = { Text("Note") },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 200.dp)
        )
        if (body.length > NotesRepo.NOTE_WARN_BYTES / 2) { // ~1 MB (UTF-16 chars ≈ 2 bytes)
            Text(
                androidx.compose.ui.res.stringResource(com.petika.app.R.string.note_very_long),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(8.dp))

        // ---- voice note: record / play / rename / delete ----
        if (voiceFile == null) {
            OutlinedButton(onClick = { showRecorder = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Mic, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Record voice note")
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.55f), CircleShape),
                verticalAlignment = Alignment.CenterVertically
            ) {
                voiceUri?.let { VoicePlayerRow(uri = it) }
                Text(
                    voiceName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF333333),
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { renamingVoice = true }) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = "Rename",
                        tint = Color(0xFF333333),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = {
                    val f = voiceFile
                    voiceFile = null
                    f?.let { scope.launch { deleteVoiceFile(context, it) } }
                }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete voice note",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        Button(
            onClick = { onSave(title.trim(), body, color, voiceFile, voiceName) },
            enabled = title.isNotBlank() || body.isNotBlank() || voiceFile != null,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save") }
    }

    if (showRecorder) {
        VoiceRecorderDialog(
            onSaved = { file ->
                showRecorder = false
                scope.launch { voiceFile = storeVoiceFile(context, file) }
            },
            onDismiss = { showRecorder = false }
        )
    }

    if (renamingVoice) {
        var name by remember { mutableStateOf(voiceName) }
        AlertDialog(
            onDismissRequest = { renamingVoice = false },
            title = { Text("Rename voice note") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    voiceName = name.trim().ifBlank { "Voice note" }
                    renamingVoice = false
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renamingVoice = false }) { Text("Cancel") }
            }
        )
    }
}

// ---- voice-note storage: files live in the vault's VoiceNotes folder ----

private const val VOICE_DIR = "Voice"

private suspend fun storeVoiceFile(context: android.content.Context, local: java.io.File): String? =
    withContext(Dispatchers.IO) {
        val dir = VaultJson.subFolder(context, VOICE_DIR) ?: return@withContext null
        val target = dir.createFile("audio/mp4", local.name) ?: return@withContext null
        local.inputStream().use { input ->
            context.contentResolver.openOutputStream(target.uri)?.use { out ->
                input.copyTo(out)
            }
        }
        local.delete()
        target.name
    }

private suspend fun voiceFileUri(context: android.content.Context, name: String): android.net.Uri? =
    VaultJson.subFolder(context, VOICE_DIR)?.findFile(name)?.uri
        ?: VaultJson.subFolder(context, "VoiceNotes")?.findFile(name)?.uri

private suspend fun deleteVoiceFile(context: android.content.Context, name: String) {
    withContext(Dispatchers.IO) {
        VaultJson.subFolder(context, VOICE_DIR)?.findFile(name)?.delete()
    }
}
