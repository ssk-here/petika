package com.petika.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.petika.app.data.LinksRepo
import com.petika.app.data.SavedLink
import com.petika.app.data.SettingsStore
import com.petika.app.data.ShareInbox
import com.petika.app.ui.theme.IconBadge
import kotlinx.coroutines.launch

@Composable
fun LinksScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val links by LinksRepo.links.collectAsState()

    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<SavedLink?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    // Link shared in from another app (Instagram etc.) → open the add dialog prefilled.
    val sharedUrl by ShareInbox.pendingUrl.collectAsState()
    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) showAdd = true
    }

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) LinksRepo.load(context)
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
                label = { Text("Search title, tag or link") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { showAdd = true }, enabled = vaultUriStr != null) {
                Icon(Icons.Filled.Add, contentDescription = "Add link")
            }
        }
        Spacer(Modifier.height(8.dp))

        if (vaultUriStr == null) {
            Card {
                Text(
                    "Links are saved as links.json in your vault folder. " +
                        "Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        val q = query.trim().lowercase()
        val filtered =
            if (q.isEmpty()) links
            else links.filter { l ->
                l.title.lowercase().contains(q) ||
                    l.url.lowercase().contains(q) ||
                    l.tags.any { it.lowercase().contains(q) }
            }

        if (filtered.isEmpty()) {
            Text(
                if (links.isEmpty())
                    "No links yet. In Instagram choose Share → Copy link, then tap ＋ here."
                else "Nothing matches \"$query\".",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyColumn {
            items(filtered.size, key = { filtered[it].id }) { i ->
                val link = filtered[i]
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable { openLink(context, link.url) }
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(Icons.Filled.Link)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                link.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (link.tags.isNotEmpty()) {
                                Text(
                                    link.tags.joinToString(" ") { "#$it" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                link.url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { editing = link }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit")
                        }
                        IconButton(onClick = {
                            scope.launch {
                                LinksRepo.update(context) { list ->
                                    list.filter { it.id != link.id }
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

    if (showAdd) {
        LinkDialog(
            existing = null,
            initialUrl = sharedUrl ?: "",
            onConfirm = { title, url, tags ->
                scope.launch {
                    LinksRepo.update(context) { it + SavedLink(title = title, url = url, tags = tags) }
                }
                ShareInbox.pendingUrl.value = null
                showAdd = false
            },
            onDismiss = {
                ShareInbox.pendingUrl.value = null
                showAdd = false
            }
        )
    }

    editing?.let { link ->
        LinkDialog(
            existing = link,
            onConfirm = { title, url, tags ->
                scope.launch {
                    LinksRepo.update(context) { list ->
                        list.map {
                            if (it.id == link.id) it.copy(title = title, url = url, tags = tags)
                            else it
                        }
                    }
                }
                editing = null
            },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun LinkDialog(
    existing: SavedLink?,
    onConfirm: (title: String, url: String, tags: List<String>) -> Unit,
    onDismiss: () -> Unit,
    initialUrl: String = ""
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var url by remember { mutableStateOf(existing?.url ?: initialUrl) }
    var tagsText by remember { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add link" else "Edit link") },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Link (paste here)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma separated)") },
                    supportingText = { Text("e.g. recipe, gym, funny") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val tags = tagsText.split(",")
                        .map { it.trim().removePrefix("#") }
                        .filter { it.isNotEmpty() }
                    onConfirm(title.trim(), url.trim(), tags)
                },
                enabled = title.isNotBlank() && url.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun openLink(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}
