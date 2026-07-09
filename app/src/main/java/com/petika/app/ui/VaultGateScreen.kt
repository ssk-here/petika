package com.petika.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.petika.app.R
import com.petika.app.data.BackupManager
import com.petika.app.data.SettingsStore
import kotlinx.coroutines.launch

/**
 * Mandatory first-run gate: pick a vault folder, OR restore from a backup (R-2a).
 * Shown again on later launches only if the stored folder became unreachable.
 */
@Composable
fun VaultGateScreen(reconnecting: Boolean = false) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var newerVersion by remember { mutableStateOf(false) }
    var pendingZip by remember { mutableStateOf<Uri?>(null) }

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

    // Restore: pick the zip first (validate before committing to a folder, R-2a), then a folder.
    val pickRestoreFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folderUri ->
        val zip = pendingZip
        if (folderUri != null && zip != null) {
            context.contentResolver.takePersistableUriPermission(
                folderUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            scope.launch {
                busy = true; error = null; newerVersion = false
                val dest = DocumentFile.fromTreeUri(context, folderUri)
                val result = if (dest == null) Result.failure(Exception("Could not open that folder."))
                else BackupManager.restoreBackup(context, zip, destRoot = dest)
                result.fold(
                    onSuccess = {
                        // Commit the vault only after a successful restore → app opens with data.
                        store.setVaultUri(folderUri.toString())
                    },
                    onFailure = { e ->
                        if (e is BackupManager.NewerBackupException) newerVersion = true
                        else error = e.message ?: "Restore failed."
                    }
                )
                busy = false
            }
        }
    }
    val pickZip = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingZip = uri
            pickRestoreFolder.launch(null)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(104.dp).background(Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painterResource(R.drawable.ic_nest),
                contentDescription = null,
                modifier = Modifier.size(88.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            if (reconnecting) stringResource(R.string.gate_unreachable_title)
            else stringResource(R.string.gate_welcome),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.app_tagline),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(12.dp))
        Text(
            if (reconnecting)
                "Your vault folder can't be reached right now — it may be on storage that's " +
                    "disconnected (an SD card or USB drive), or its permission was cleared.\n\n" +
                    "Your data is not lost. Reconnect that storage and reopen Petika, or pick the " +
                    "same folder again below."
            else
                "Petika keeps everything — calendar, reminders, expenses, notes, files — as plain " +
                    "files in ONE folder on your phone that you own.\n\n" +
                    "Choose that folder, or restore a previous backup. This is required before the " +
                    "app can start.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))

        if (busy) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("Restoring…", style = MaterialTheme.typography.bodyMedium)
        } else {
            Button(onClick = { pickTree.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gate_choose_folder))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { pickZip.launch(arrayOf("application/zip")) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.gate_restore)) }
        }

        if (newerVersion) {
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "This backup was made with a newer version of Petika. Update the app to restore it.",
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { openPlayStore(context) }) { Text("Update on Play Store") }
                }
            }
        }
        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }

        Spacer(Modifier.height(16.dp))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                if (reconnecting)
                    "Tip: pick the exact same folder you used before and your data reappears."
                else
                    "Your choice is remembered across app updates — you will not be asked again. " +
                        "Restore uses an empty folder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

/** Launch Play Store (implicit intent — no INTERNET permission needed), web fallback. */
private fun openPlayStore(context: android.content.Context) {
    val pkg = context.packageName
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
    runCatching { context.startActivity(market) }
        .recoverCatching { context.startActivity(web) }
}
