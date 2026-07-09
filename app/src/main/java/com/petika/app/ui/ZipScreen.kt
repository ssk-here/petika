package com.petika.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.petika.app.data.BackupManager
import com.petika.app.data.Repos
import com.petika.app.data.SettingsStore
import com.petika.app.data.VaultBootstrap
import com.petika.app.ui.theme.IconBadge
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ZipScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val inProgress by BackupManager.inProgress.collectAsState()

    var backups by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    var showConfirm by remember { mutableStateOf(false) }
    var resultPath by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var includeMedia by remember { mutableStateOf(true) }
    var estimate by remember { mutableStateOf<Long?>(null) }
    var hasContent by remember { mutableStateOf(true) }
    var restoreMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vaultUriStr, refresh) {
        if (vaultUriStr != null) {
            backups = BackupManager.listBackups(context)
            hasContent = BackupManager.vaultHasContent(context)
        }
    }
    LaunchedEffect(vaultUriStr, includeMedia, refresh) {
        if (vaultUriStr != null) estimate = BackupManager.estimateBackupBytes(context, includeMedia)
    }

    val restorePick = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                restoreMsg = null
                errorMsg = null
                val res = BackupManager.restoreBackup(context, uri)
                res.fold(
                    onSuccess = { n ->
                        VaultBootstrap.ensure(context)
                        Repos.reloadAll(context)
                        restoreMsg = "Restored $n files — your data is back."
                        refresh++
                    },
                    onFailure = { errorMsg = it.message ?: "Restore failed." }
                )
            }
        }
    }

    val lastBackup = backups.firstOrNull()
    val lastBackupLabel = lastBackup?.let {
        BackupManager.parseBackupDate(it.first) ?: it.first
    } ?: "never"

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Filled.Archive)
            Spacer(Modifier.width(12.dp))
            Text("Zip data", style = MaterialTheme.typography.headlineMedium)
        }

        Text(
            "Creates a single zip of everything in your nest — all JSON data and every " +
                "Vault file. Use it as a backup, email it to yourself, or copy it to a " +
                "new phone and restore it there.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (vaultUriStr == null) {
            Card {
                Text(
                    "Set up the Vault first — backups are created inside your vault folder.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Last backup", modifier = Modifier.weight(1f))
                    Text(
                        lastBackupLabel,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Estimated size", modifier = Modifier.weight(1f))
                    Text(
                        estimate?.let { formatZipSize(it) } ?: "…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = includeMedia, onCheckedChange = { includeMedia = it })
            Text(
                "Include photos & videos (large). Uncheck for a small JSON + Documents backup.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        Button(
            onClick = { showConfirm = true },
            enabled = !inProgress,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (inProgress) "Working…" else "Create backup zip")
        }

        if (inProgress) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                "Working… secure.txt is included but stays encrypted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        resultPath?.let { path ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Backup created ✓", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(path, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(path))
                        Toast.makeText(context, "Path copied", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Copy path")
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open your Files app at this location to email the zip or copy it " +
                            "to your new phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        restoreMsg?.let { msg ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(msg, modifier = Modifier.padding(16.dp))
            }
        }

        errorMsg?.let { msg ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        // ---------- restore ----------
        Text("Restore", style = MaterialTheme.typography.titleMedium)
        if (hasContent) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "Restore brings a backup zip back into an empty vault. This vault " +
                        "already has data, so restore is disabled — set up Petika on a " +
                        "fresh vault folder to restore there.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            OutlinedButton(
                onClick = { restorePick.launch(arrayOf("application/zip")) },
                enabled = !inProgress,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Restore from a backup zip")
            }
        }

        if (backups.isNotEmpty()) {
            Text("All backups", style = MaterialTheme.typography.titleMedium)
            backups.forEach { (name, size) ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            // Renamed zips fail strict date parsing — still list them (undated).
                            Text(
                                BackupManager.parseBackupDate(name) ?: name,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            formatZipSize(size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        // ---------- switching phones guide (R-3) ----------
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Switching phones?", style = MaterialTheme.typography.titleSmall)
                Text(
                    "On this phone:\n" +
                        "1. Tap Create backup zip.\n" +
                        "2. Copy the zip to the new phone any way you like — email, USB, SD card, " +
                        "or a file-transfer app. (Petika never sends your data anywhere; moving the " +
                        "file is up to you.)\n\n" +
                        "On the new phone:\n" +
                        "3. Install Petika.\n" +
                        "4. On the welcome screen choose \"Restore from a backup\", pick the zip, " +
                        "then pick an empty folder.\n" +
                        "5. Everything returns — including Secure notes, unlocked with your password. " +
                        "Re-enable fingerprint after the first unlock.\n\n" +
                        "Backups made before version 1.0 don't include Secure notes; reminders resume " +
                        "automatically after restore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Create backup?") },
            text = {
                Text(
                    (if (includeMedia) "All JSON data and Vault files" else
                        "JSON data and Documents (photos & videos excluded)") +
                        " will be zipped — including secure.txt, which stays encrypted.\n\n" +
                        "Estimated size: ${estimate?.let { formatZipSize(it) } ?: "…"}\n" +
                        "Last backup: $lastBackupLabel"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirm = false
                    errorMsg = null
                    resultPath = null
                    restoreMsg = null
                    scope.launch {
                        val result = BackupManager.createBackup(context, includeMedia)
                        result.fold(
                            onSuccess = { resultPath = it },
                            onFailure = { errorMsg = it.message ?: "Backup failed." }
                        )
                        refresh++
                    }
                }) { Text("Zip now") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

private fun formatZipSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
