package com.petika.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.petika.app.data.Attachment
import com.petika.app.data.AttachmentType
import com.petika.app.data.MemoriesRepo
import com.petika.app.data.Memory
import com.petika.app.data.SettingsStore
import com.petika.app.ui.theme.IconBadge
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.UUID

private enum class SortMode(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), ALPHA("Alphabetical")
}

private enum class DateFilter(val label: String) {
    RECENT("Recent"), TODAY("Today"), MONTH("This Month"), YEAR("This Year"), ALL("All")
}

private enum class NewMemoryAction { NONE, NOTE, PHOTOS, VIDEO, VOICE, FILES }

private fun typeIcon(type: AttachmentType): ImageVector = when (type) {
    AttachmentType.PHOTO -> Icons.Filled.Photo
    AttachmentType.VIDEO -> Icons.Filled.Videocam
    AttachmentType.VOICE -> Icons.Filled.Mic
    AttachmentType.NOTE -> Icons.Filled.Description
    AttachmentType.FILE -> Icons.AutoMirrored.Filled.InsertDriveFile
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoriesScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = null)
    val memories by MemoriesRepo.memories.collectAsState()

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != null) MemoriesRepo.load(context)
    }

    var query by rememberSaveable { mutableStateOf("") }
    var sort by remember { mutableStateOf(SortMode.NEWEST) }
    var dateFilter by remember { mutableStateOf(DateFilter.RECENT) }
    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    var typeFilter by remember { mutableStateOf<AttachmentType?>(null) }
    var calMonth by remember { mutableStateOf(YearMonth.now()) }
    var showSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf(NewMemoryAction.NONE) }

    BackHandler(enabled = editorOpen) { editorOpen = false }

    if (editorOpen) {
        MemoryEditor(
            existing = memories.find { it.id == editingId },
            initialAction = pendingAction,
            onDone = { editorOpen = false; pendingAction = NewMemoryAction.NONE },
        )
        return
    }

    val today = LocalDate.now()
    val q = query.trim().lowercase()
    val filtered = memories
        .filter { m ->
            q.isEmpty() || m.title.lowercase().contains(q) ||
                m.description.lowercase().contains(q) ||
                m.date.contains(q) ||
                m.tags.any { it.lowercase().contains(q) }
        }
        .filter { m -> typeFilter == null || m.attachments.any { it.type == typeFilter } }
        .filter { m ->
            val d = runCatching { LocalDate.parse(m.date) }.getOrNull() ?: return@filter false
            when {
                selectedDay != null -> d == selectedDay
                dateFilter == DateFilter.TODAY -> d == today
                dateFilter == DateFilter.MONTH -> YearMonth.from(d) == YearMonth.from(today)
                dateFilter == DateFilter.YEAR -> d.year == today.year
                else -> true // RECENT and ALL are date-unbounded
            }
        }
    val sorted = when (sort) {
        SortMode.NEWEST -> filtered.sortedByDescending { it.date }
        SortMode.OLDEST -> filtered.sortedBy { it.date }
        SortMode.ALPHA -> filtered.sortedBy { it.title.lowercase() }
    }
    val shown =
        if (dateFilter == DateFilter.RECENT && selectedDay == null)
            sorted.sortedByDescending { it.date }.take(10)
        else sorted

    val daysWithMemories = remember(memories, calMonth) {
        memories.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .filter { YearMonth.from(it) == calMonth }
            .map { it.dayOfMonth }
            .toSet()
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        Icons.Filled.Favorite,
                        container = MaterialTheme.colorScheme.errorContainer,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("Memories", style = MaterialTheme.typography.headlineMedium)
                }
            }

            if (vaultUriStr == null) {
                item { Text("Set up the vault first.") }
                return@LazyColumn
            }

            // ---- horizontal calendar navigation ----
            item {
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { calMonth = calMonth.minusYears(1) }) {
                            Text("«", style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = { calMonth = calMonth.minusMonths(1) }) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous month")
                        }
                        Text(
                            calMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { calMonth = calMonth.plusMonths(1) }) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Next month")
                        }
                        IconButton(onClick = { calMonth = calMonth.plusYears(1) }) {
                            Text("»", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(calMonth.lengthOfMonth()) { i ->
                            val date = calMonth.atDay(i + 1)
                            val isSelected = selectedDay == date
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.shapes.small
                                    )
                                    .clickable {
                                        selectedDay = if (isSelected) null else date
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    "${i + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                Box(
                                    Modifier
                                        .size(5.dp)
                                        .background(
                                            when {
                                                isSelected && (i + 1) in daysWithMemories ->
                                                    MaterialTheme.colorScheme.onPrimary
                                                (i + 1) in daysWithMemories ->
                                                    MaterialTheme.colorScheme.primary
                                                else -> androidx.compose.ui.graphics.Color.Transparent
                                            },
                                            CircleShape
                                        )
                                )
                            }
                        }
                    }
                }
            }

            // ---- quick date filters ----
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DateFilter.entries.forEach { f ->
                        FilterChip(
                            selected = dateFilter == f && selectedDay == null,
                            onClick = { dateFilter = f; selectedDay = null },
                            label = { Text(f.label) }
                        )
                    }
                }
            }

            // ---- search + sort + type filters ----
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search title, tag, date") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SortMode.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(if (s == sort) "✓ ${s.label}" else s.label) },
                                    onClick = { sort = s; showSortMenu = false }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        AttachmentType.PHOTO to "Photos",
                        AttachmentType.VIDEO to "Videos",
                        AttachmentType.VOICE to "Voice",
                        AttachmentType.NOTE to "Notes"
                    ).forEach { (t, label) ->
                        FilterChip(
                            selected = typeFilter == t,
                            onClick = { typeFilter = if (typeFilter == t) null else t },
                            label = { Text(label) },
                            leadingIcon = {
                                Icon(typeIcon(t), contentDescription = null, Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }

            if (shown.isEmpty()) {
                item {
                    Text(
                        if (memories.isEmpty())
                            "No memories yet — tap ＋ to capture your first life moment."
                        else "No memories match the current filters.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---- timeline ----
            items(shown.size, key = { shown[it].id }) { i ->
                val m = shown[i]
                MemoryCard(memory = m, onClick = {
                    editingId = m.id
                    pendingAction = NewMemoryAction.NONE
                    editorOpen = true
                })
            }
            item { Spacer(Modifier.height(88.dp)) }
        }

        FloatingActionButton(
            onClick = { showSheet = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = "New memory")
        }
    }

    if (showSheet) {
        ModalBottomSheet(onDismissRequest = { showSheet = false }) {
            Column(Modifier.padding(bottom = 32.dp)) {
                Text(
                    "New Memory",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                )
                listOf(
                    Triple(NewMemoryAction.NOTE, Icons.Filled.Description, "Write Note"),
                    Triple(NewMemoryAction.PHOTOS, Icons.Filled.Photo, "Add Photos"),
                    Triple(NewMemoryAction.VIDEO, Icons.Filled.Videocam, "Add Video"),
                    Triple(NewMemoryAction.VOICE, Icons.Filled.Mic, "Record Voice"),
                    Triple(NewMemoryAction.FILES, Icons.AutoMirrored.Filled.InsertDriveFile, "Import Files")
                ).forEach { (action, icon, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSheet = false
                                editingId = null
                                pendingAction = action
                                editorOpen = true
                            }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                TextButton(
                    onClick = { showSheet = false },
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun MemoryCard(memory: Memory, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp)) {
            val d = runCatching { LocalDate.parse(memory.date) }.getOrNull()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.shapes.medium
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    d?.dayOfMonth?.toString() ?: "?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    d?.format(DateTimeFormatter.ofPattern("MMM yy")) ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    memory.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (memory.description.isNotBlank()) {
                    Text(
                        memory.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (memory.tags.isNotEmpty()) {
                    Text(
                        memory.tags.joinToString(" ") { "#$it" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (memory.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        memory.attachments.groupBy { it.type }.forEach { (type, list) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    typeIcon(type),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    "×${list.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryEditor(
    existing: Memory?,
    initialAction: NewMemoryAction,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val memoryId = remember { existing?.id ?: UUID.randomUUID().toString() }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var tagsText by remember { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }
    var date by remember {
        mutableStateOf(
            existing?.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: LocalDate.now()
        )
    }
    val attachments = remember { (existing?.attachments ?: emptyList()).toMutableStateList() }
    val newFiles = remember { mutableListOf<String>() } // for cleanup on discard

    var showRecorder by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    fun importUris(uris: List<android.net.Uri>, type: AttachmentType) {
        scope.launch {
            uris.forEach { uri ->
                MemoriesRepo.importUri(context, memoryId, uri)?.let { stored ->
                    newFiles += stored
                    attachments += Attachment(
                        type = type,
                        name = stored.substringAfter('-'),
                        file = stored
                    )
                }
            }
        }
    }

    val pickPhotos = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { importUris(it, AttachmentType.PHOTO) }
    val pickVideos = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { importUris(it, AttachmentType.VIDEO) }
    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { importUris(it, AttachmentType.FILE) }

    LaunchedEffect(Unit) {
        when (initialAction) {
            NewMemoryAction.NOTE -> showNoteDialog = true
            NewMemoryAction.PHOTOS -> pickPhotos.launch("image/*")
            NewMemoryAction.VIDEO -> pickVideos.launch("video/*")
            NewMemoryAction.VOICE -> showRecorder = true
            NewMemoryAction.FILES -> pickFiles.launch(arrayOf("*/*"))
            NewMemoryAction.NONE -> {}
        }
    }

    fun discard() {
        scope.launch {
            newFiles.forEach { MemoriesRepo.deleteAttachmentFile(context, it) }
            onDone()
        }
    }
    BackHandler { discard() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { discard() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                if (existing == null) "New memory" else "Edit memory",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            if (existing != null) {
                IconButton(onClick = { showDelete = true }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Description (optional)") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = tagsText,
            onValueChange = { tagsText = it },
            label = { Text("Tags (comma separated)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Date:", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { showDatePicker = true }) {
                Text(date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")))
            }
        }

        Text("Attachments", style = MaterialTheme.typography.titleMedium)
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(false, { pickPhotos.launch("image/*") }, { Text("＋ Photos") })
            FilterChip(false, { pickVideos.launch("video/*") }, { Text("＋ Video") })
            FilterChip(false, { showRecorder = true }, { Text("＋ Voice") })
            FilterChip(false, { showNoteDialog = true }, { Text("＋ Note") })
            FilterChip(false, { pickFiles.launch(arrayOf("*/*")) }, { Text("＋ Files") })
        }

        attachments.forEachIndexed { index, att ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (att.type == AttachmentType.VOICE && att.file != null) {
                        var uri by remember { mutableStateOf<android.net.Uri?>(null) }
                        LaunchedEffect(att.file) {
                            uri = MemoriesRepo.fileUri(context, att.file)
                        }
                        uri?.let { VoicePlayerRow(uri = it) }
                    } else {
                        Icon(
                            typeIcon(att.type),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        att.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                when {
                                    att.type == AttachmentType.NOTE -> showNoteDialog = true
                                    att.file != null -> scope.launch {
                                        MemoriesRepo.fileUri(context, att.file)?.let { uri ->
                                            try {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW)
                                                        .setDataAndType(
                                                            uri,
                                                            context.contentResolver.getType(uri) ?: "*/*"
                                                        )
                                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                )
                                            } catch (_: ActivityNotFoundException) {
                                                Toast.makeText(
                                                    context, "No app can open this",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    }
                                }
                            }
                    )
                    IconButton(onClick = { renaming = index }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Rename", Modifier.size(18.dp))
                    }
                    IconButton(onClick = {
                        val removed = attachments.removeAt(index)
                        removed.file?.let { f ->
                            scope.launch { MemoriesRepo.deleteAttachmentFile(context, f) }
                        }
                    }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Button(
            onClick = {
                scope.launch {
                    val tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    val memory = Memory(
                        id = memoryId,
                        title = title.trim().ifBlank { "Memory" },
                        description = description.trim(),
                        date = date.toString(),
                        tags = tags,
                        attachments = attachments.toList()
                    )
                    MemoriesRepo.update(context) { list ->
                        if (existing != null) list.map { if (it.id == memory.id) memory else it }
                        else list + memory
                    }
                    onDone()
                }
            },
            enabled = title.isNotBlank() || attachments.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save memory") }
        Spacer(Modifier.height(24.dp))
    }

    if (showRecorder) {
        VoiceRecorderDialog(
            onSaved = { file ->
                showRecorder = false
                scope.launch {
                    MemoriesRepo.importLocalFile(context, memoryId, file, "audio/mp4")
                        ?.let { stored ->
                            newFiles += stored
                            attachments += Attachment(
                                type = AttachmentType.VOICE,
                                name = "Voice recording",
                                file = stored
                            )
                        }
                }
            },
            onDismiss = { showRecorder = false }
        )
    }

    if (showNoteDialog) {
        val existingNote = attachments.indexOfFirst { it.type == AttachmentType.NOTE }
        var noteText by remember {
            mutableStateOf(attachments.getOrNull(existingNote)?.text ?: "")
        }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("Note") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (existingNote >= 0) {
                        attachments[existingNote] =
                            attachments[existingNote].copy(text = noteText)
                    } else {
                        attachments += Attachment(
                            type = AttachmentType.NOTE, name = "Note", text = noteText
                        )
                    }
                    showNoteDialog = false
                }, enabled = noteText.isNotBlank()) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) { Text("Cancel") }
            }
        )
    }

    renaming?.let { index ->
        var name by remember { mutableStateOf(attachments[index].name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename attachment") },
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
                    attachments[index] = attachments[index].copy(name = name.trim())
                    renaming = null
                }, enabled = name.isNotBlank()) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }

    if (showDatePicker) {
        val pickerState = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = date.toEpochDay() * 86_400_000L
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        date = LocalDate.ofEpochDay(it / 86_400_000L)
                    }
                    showDatePicker = false
                }) { Text("Set") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            androidx.compose.material3.DatePicker(state = pickerState)
        }
    }

    if (showDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete this memory?") },
            text = { Text("The memory and all its attachments will be permanently deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    scope.launch {
                        MemoriesRepo.deleteMemory(context, existing)
                        onDone()
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancel") } }
        )
    }
}
