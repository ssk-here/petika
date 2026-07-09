package com.petika.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.petika.app.data.AtomicJson
import com.petika.app.data.SettingsStore
import com.petika.app.data.VaultBootstrap
import com.petika.app.data.VaultIndex
import com.petika.app.ui.theme.IconBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VaultScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    var refresh by remember { mutableIntStateOf(0) }
    var currentFolder by remember { mutableStateOf<DocumentFile?>(null) }
    var busy by remember { mutableStateOf(false) }

    val pickTree = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            scope.launch { store.setVaultUri(uri.toString()) }
        }
    }

    val addFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val folder = currentFolder
        if (folder != null && uris.isNotEmpty()) {
            scope.launch {
                busy = true
                withContext(Dispatchers.IO) {
                    uris.forEach { copyIntoFolder(context, it, folder) }
                }
                VaultIndex.sync(context)
                busy = false
                refresh++
            }
        }
    }

    val root = remember(vaultUriStr) {
        vaultUriStr?.let { DocumentFile.fromTreeUri(context, Uri.parse(it)) }
    }

    // First-time-only onboarding when opening the Documents folder.
    val docsIntroSeen by store.documentsIntroSeen.collectAsState(initial = true)
    var pendingDocsFolder by remember { mutableStateOf<DocumentFile?>(null) }

    BackHandler(enabled = currentFolder != null || pendingDocsFolder != null) {
        currentFolder = null
        pendingDocsFolder = null
    }

    when {
        root == null -> VaultSetup(onPick = { pickTree.launch(null) })
        pendingDocsFolder != null -> DocumentsOnboarding(
            onContinue = {
                scope.launch { store.setDocumentsIntroSeen() }
                currentFolder = pendingDocsFolder
                pendingDocsFolder = null
            },
            onNotNow = { pendingDocsFolder = null }
        )
        currentFolder == null -> FolderList(
            root = root,
            refresh = refresh,
            busy = busy,
            onOpen = { folder ->
                if (folder.name == "Documents" && !docsIntroSeen) pendingDocsFolder = folder
                else currentFolder = folder
            },
            onChanged = { refresh++ }
        )
        else -> FileList(
            folder = currentFolder!!,
            protected = VaultBootstrap.isInternal(currentFolder!!.name),
            refresh = refresh,
            busy = busy,
            onAddFiles = { addFiles.launch(arrayOf("*/*")) },
            onChanged = { refresh++ },
            onBack = { currentFolder = null }
        )
    }
}

@Composable
private fun VaultSetup(onPick: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Filled.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        Text("Set up your vault", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Choose (or create) a folder on your phone where Petika will keep your " +
                "important files and notes. The folder stays visible in your file manager.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onPick) { Text("Choose vault location") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderList(
    root: DocumentFile,
    refresh: Int,
    busy: Boolean,
    onOpen: (DocumentFile) -> Unit,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showNewFolder by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<DocumentFile?>(null) }
    var renameFor by remember { mutableStateOf<DocumentFile?>(null) }
    var deleteFor by remember { mutableStateOf<DocumentFile?>(null) }

    val descriptions by VaultIndex.descriptions.collectAsState()
    LaunchedEffect(Unit) { VaultIndex.load(context) }

    // The Memories folder belongs to the Memories feature, not the Vault UI.
    val folders = remember(refresh, root) {
        root.listFiles()
            .filter { it.isDirectory && it.name != VaultBootstrap.MEMORIES_FOLDER }
            .sortedBy { it.name?.lowercase() ?: "" }
    }
    val fileCounts = remember(refresh, root) {
        folders.associate { dir ->
            (dir.name ?: "") to dir.listFiles().count { !it.isDirectory }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text("Vault", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
            if (folders.isEmpty()) {
                Text(
                    "No folders yet — tap \"New folder\" to create one.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyColumn {
                items(folders.size) { i ->
                    val f = folders[i]
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .combinedClickable(
                                onClick = { onOpen(f) },
                                onLongClick = { menuFor = f }
                            )
                    ) {
                        Row(
                            Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconBadge(
                                folderIcon(f.name),
                                container = MaterialTheme.colorScheme.primaryContainer,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    f.name ?: "(unnamed)",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                descriptions[f.name]?.let { desc ->
                                    Text(
                                        desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val count = fileCounts[f.name] ?: 0
                                Text(
                                    if (count == 1) "1 file" else "$count files",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { showNewFolder = true },
            icon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
            text = { Text("New folder") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showNewFolder) {
        NewFolderDialog(
            onConfirm = { name, description ->
                scope.launch {
                    withContext(Dispatchers.IO) { root.createDirectory(name) }
                    VaultIndex.setDescription(context, name, description)
                    onChanged()
                }
                showNewFolder = false
            },
            onDismiss = { showNewFolder = false }
        )
    }

    menuFor?.let { f ->
        if (VaultBootstrap.isInternal(f.name)) {
            AlertDialog(
                onDismissRequest = { menuFor = null },
                title = { Text("System folder") },
                text = {
                    Text(
                        "\"${f.name}\" is part of Petika's vault structure and can't be " +
                            "renamed or deleted. It is recreated automatically if removed."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { menuFor = null }) { Text("OK") }
                }
            )
        } else {
            ItemMenuDialog(
                name = f.name ?: "(unnamed)",
                onRename = { renameFor = f; menuFor = null },
                onDelete = { deleteFor = f; menuFor = null },
                onDismiss = { menuFor = null }
            )
        }
    }

    renameFor?.let { f ->
        TextInputDialog(
            title = "Rename folder",
            label = "New name",
            initial = f.name ?: "",
            confirmLabel = "Rename",
            onConfirm = { name ->
                scope.launch {
                    val oldName = f.name ?: ""
                    withContext(Dispatchers.IO) { f.renameTo(name) }
                    VaultIndex.renameFolder(context, oldName, name)
                    onChanged()
                }
                renameFor = null
            },
            onDismiss = { renameFor = null }
        )
    }

    deleteFor?.let { f ->
        ConfirmDeleteDialog(
            name = f.name ?: "(unnamed)",
            message = "The folder and everything inside it will be permanently deleted.",
            onConfirm = {
                scope.launch {
                    val name = f.name ?: ""
                    withContext(Dispatchers.IO) { f.delete() }
                    VaultIndex.setDescription(context, name, null)
                    onChanged()
                }
                deleteFor = null
            },
            onDismiss = { deleteFor = null }
        )
    }
}

@Composable
private fun NewFolderDialog(
    onConfirm: (name: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New folder") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (required)") },
                    supportingText = { Text("What will you keep in this folder?") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), description.trim()) },
                enabled = name.isNotBlank() && description.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileList(
    folder: DocumentFile,
    protected: Boolean,
    refresh: Int,
    busy: Boolean,
    onAddFiles: () -> Unit,
    onChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showNewNote by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<DocumentFile?>(null) }
    var renameFor by remember { mutableStateOf<DocumentFile?>(null) }
    var deleteFor by remember { mutableStateOf<DocumentFile?>(null) }

    // Hide the crash-safety sidecars (*.tmp, *.corrupt-*) from the file list.
    val files = remember(refresh, folder) {
        folder.listFiles()
            .filter { !it.isDirectory && !AtomicJson.isSidecar(it.name ?: "") }
            .sortedBy { it.name?.lowercase() ?: "" }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                folder.name ?: "Folder",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddFiles) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Add files")
            }
            OutlinedButton(onClick = { showNewNote = true }) { Text("New note") }
        }
        Spacer(Modifier.height(8.dp))
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
        if (files.isEmpty()) {
            Text(
                "Empty — use \"Add files\" to copy files here from anywhere on your phone.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn {
            items(files.size) { i ->
                val f = files[i]
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .combinedClickable(
                            onClick = { openFile(context, f) },
                            onLongClick = { menuFor = f }
                        )
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(Icons.AutoMirrored.Filled.InsertDriveFile)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                f.name ?: "(unnamed)",
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                formatSize(f.length()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewNote) {
        NewNoteDialog(
            onConfirm = { title, content ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val doc = folder.createFile("text/plain", title.ifBlank { "note" })
                        doc?.let {
                            context.contentResolver.openOutputStream(it.uri)?.use { os ->
                                os.write(content.toByteArray())
                            }
                        }
                    }
                    VaultIndex.sync(context)
                    onChanged()
                }
                showNewNote = false
            },
            onDismiss = { showNewNote = false }
        )
    }

    menuFor?.let { f ->
        if (protected) {
            AlertDialog(
                onDismissRequest = { menuFor = null },
                title = { Text("Managed by Petika") },
                text = {
                    Text(
                        "\"${f.name}\" holds a Petika section's data (the " +
                            "${folder.name} folder). Edit it inside the app, not here — " +
                            "renaming or deleting it would lose that section's history."
                    )
                },
                confirmButton = { TextButton(onClick = { menuFor = null }) { Text("OK") } }
            )
        } else {
            ItemMenuDialog(
                name = f.name ?: "(unnamed)",
                onRename = { renameFor = f; menuFor = null },
                onDelete = { deleteFor = f; menuFor = null },
                onDismiss = { menuFor = null }
            )
        }
    }

    renameFor?.let { f ->
        TextInputDialog(
            title = "Rename file",
            label = "New name",
            initial = f.name ?: "",
            confirmLabel = "Rename",
            onConfirm = { name ->
                scope.launch {
                    withContext(Dispatchers.IO) { f.renameTo(name) }
                    VaultIndex.sync(context)
                    onChanged()
                }
                renameFor = null
            },
            onDismiss = { renameFor = null }
        )
    }

    deleteFor?.let { f ->
        ConfirmDeleteDialog(
            name = f.name ?: "(unnamed)",
            message = "The file will be permanently deleted.",
            onConfirm = {
                scope.launch {
                    withContext(Dispatchers.IO) { f.delete() }
                    VaultIndex.sync(context)
                    onChanged()
                }
                deleteFor = null
            },
            onDismiss = { deleteFor = null }
        )
    }
}

private fun folderIcon(name: String?): ImageVector = when (name?.lowercase()) {
    "documents" -> Icons.Filled.Description
    "photos" -> Icons.Filled.Photo
    "videos" -> Icons.Filled.Videocam
    "backups" -> Icons.Filled.Archive
    else -> Icons.Filled.Folder
}

/**
 * First-time-only onboarding shown when the user opens Vault → Documents.
 * Once "Continue" is pressed, documents_intro_seen is stored and this never
 * appears again.
 */
@Composable
private fun DocumentsOnboarding(onContinue: () -> Unit, onNotNow: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconBadge(
            Icons.Filled.Description,
            container = MaterialTheme.colorScheme.primaryContainer,
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Spacer(Modifier.height(20.dp))
        Text(
            "Keep your important documents safe.",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Store your important personal documents securely on your device.\n\n" +
                "Nothing is uploaded.\n\n" +
                "Everything remains completely offline.\n\n" +
                "Only you have access.\n\n" +
                "You can read and copy these files anytime with any app — but don't " +
                "edit, rename, or delete them outside Petika.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(28.dp))
        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
        TextButton(onClick = onNotNow) { Text("Not now") }
    }
}

// ---------- shared dialogs & helpers ----------

@Composable
private fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun NewNoteDialog(
    onConfirm: (title: String, content: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New note") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Note") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title.trim(), content) },
                enabled = content.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ItemMenuDialog(
    name: String,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = { Text("What do you want to do?") },
        confirmButton = {
            Row {
                TextButton(onClick = onRename) { Text("Rename") }
                TextButton(onClick = onDelete) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ConfirmDeleteDialog(
    name: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"$name\"?") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun copyIntoFolder(context: Context, src: Uri, folder: DocumentFile) {
    val resolver = context.contentResolver
    val name = DocumentFile.fromSingleUri(context, src)?.name
        ?: "file-${System.currentTimeMillis()}"
    val mime = resolver.getType(src) ?: "application/octet-stream"
    val target = folder.createFile(mime, name) ?: return
    resolver.openInputStream(src)?.use { input ->
        resolver.openOutputStream(target.uri)?.use { output ->
            input.copyTo(output)
        }
    }
}

private fun openFile(context: Context, file: DocumentFile) {
    val mime = context.contentResolver.getType(file.uri) ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.uri, mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
