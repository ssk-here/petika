package com.petika.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class Note(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val color: String = "#FFF9C4",
    val updated: String = LocalDate.now().toString(),
    /** Optional voice recording: file name inside the vault's Voice folder. */
    val voiceFile: String? = null,
    val voiceName: String = "Voice note"
)

/**
 * Notes are stored **one Markdown file per note** in `Notes/` — `<slug>-<shortId>.md`
 * with a JSON frontmatter block ([NotesMarkdown]). Editing one note rewrites only that
 * small file (atomic), never the others, so the section scales without O(all-notes)
 * writes. A hard 10 MB cap per note file guards against runaway content.
 */
object NotesRepo {

    private const val FOLDER = VaultBootstrap.NOTES_FOLDER
    private val PATH = listOf(FOLDER)

    /** Hard cap per note file; save is refused above this. */
    const val NOTE_MAX_BYTES = 10 * 1024 * 1024
    /** Soft warning shown in the editor above this size. */
    const val NOTE_WARN_BYTES = 1 * 1024 * 1024

    val COLORS = listOf(
        "#FFF9C4", "#FFCCBC", "#C8E6C9", "#BBDEFB", "#E1BEE7", "#F0F0F0"
    )

    private val mutex = Mutex()
    private var loaded = false
    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes.asStateFlow()

    /** id → the note's current on-disk filename, so a title change can rename in place. */
    private val fileNames = mutableMapOf<String, String>()

    suspend fun load(context: Context) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val dir = VaultJson.folder(context, PATH)
            val names = VaultJson.listAt(context, PATH).filter { it.endsWith(NotesMarkdown.EXT) }
            val list = mutableListOf<Note>()
            fileNames.clear()
            for (name in names) {
                val text = VaultJson.readAt(context, PATH, name) ?: continue
                val modDate = dir?.findFile(name)?.lastModified()
                    ?.takeIf { it > 0 }
                    ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() }
                    ?: LocalDate.now().toString()
                val note = NotesMarkdown.parse(
                    content = text,
                    fallbackUpdated = modDate,
                    defaultColor = COLORS.first()
                )
                list.add(note)
                fileNames[note.id] = name
            }
            _notes.value = list.sortedByDescending { it.updated }
            loaded = true
        }
    }

    private suspend fun ensureLoaded(context: Context) {
        if (!loaded) load(context)
    }

    /** Write ONLY this note's file (atomic). Rejects notes over [NOTE_MAX_BYTES]. */
    suspend fun save(context: Context, note: Note): Result<Unit> = mutex.withLock {
        val content = NotesMarkdown.serialize(note)
        if (content.toByteArray(Charsets.UTF_8).size > NOTE_MAX_BYTES) {
            return@withLock Result.failure(IllegalStateException("note_too_large"))
        }
        val desired = NotesMarkdown.fileName(note)
        val existing = fileNames[note.id]
        // Title changed → rename to the new slug; if rename fails, keep the old name (identity is the id).
        var target = desired
        if (existing != null && existing != desired) {
            target = if (VaultJson.renameAt(context, PATH, existing, desired)) desired else existing
        }
        VaultJson.writeAtomicAt(context, PATH, target, content, "text/markdown")
        fileNames[note.id] = target
        _notes.value = (_notes.value.filterNot { it.id == note.id } + note)
            .sortedByDescending { it.updated }
        Result.success(Unit)
    }

    /** Delete the note's .md file and its voice recording (if any). */
    suspend fun delete(context: Context, note: Note) = mutex.withLock {
        val name = fileNames[note.id] ?: NotesMarkdown.fileName(note)
        VaultJson.deleteAt(context, PATH, name)
        note.voiceFile?.let { deleteVoice(context, it) }
        fileNames.remove(note.id)
        _notes.value = _notes.value.filterNot { it.id == note.id }
    }

    /**
     * "Capture first, organize later": store a just-recorded voice file in the vault's
     * Voice folder and create a note for it in one step (Home quick voice capture).
     */
    suspend fun addVoiceCapture(context: Context, local: java.io.File) {
        val stored = withContext(Dispatchers.IO) {
            val dir = VaultJson.subFolder(context, VaultBootstrap.VOICE_FOLDER) ?: return@withContext null
            val target = dir.createFile("audio/mp4", local.name) ?: return@withContext null
            local.inputStream().use { input ->
                context.contentResolver.openOutputStream(target.uri)?.use { out -> input.copyTo(out) }
            }
            local.delete()
            target.name
        } ?: return
        save(
            context,
            Note(
                title = "Voice capture",
                body = "",
                voiceFile = stored,
                voiceName = "Quick capture ${LocalDate.now()}"
            )
        )
    }

    private suspend fun deleteVoice(context: Context, name: String) {
        withContext(Dispatchers.IO) {
            VaultJson.subFolder(context, VaultBootstrap.VOICE_FOLDER)?.findFile(name)?.delete()
        }
    }

    // ---------- legacy single-file codec (only used by the 1→2 migration + tests) ----------

    /** Parse the legacy `Notes/notes.json` array. */
    internal fun parseLegacy(text: String): List<Note> {
        val arr = JSONObject(text).optJSONArray("notes") ?: JSONArray()
        val list = mutableListOf<Note>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                Note(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    title = o.optString("title"),
                    body = o.optString("body"),
                    color = o.optString("color", COLORS.first()),
                    updated = o.optString("updated", LocalDate.now().toString()),
                    voiceFile = o.optString("voiceFile").ifBlank { null },
                    voiceName = o.optString("voiceName", "Voice note")
                )
            )
        }
        return list
    }

    /** Kept for pre-existing tests (round-trip of the legacy array form). */
    internal fun parse(text: String): List<Note> = parseLegacy(text)

    internal fun serialize(list: List<Note>): String {
        val arr = JSONArray()
        list.forEach { n ->
            val o = JSONObject()
                .put("id", n.id).put("title", n.title).put("body", n.body)
                .put("color", n.color).put("updated", n.updated)
            n.voiceFile?.let { o.put("voiceFile", it); o.put("voiceName", n.voiceName) }
            arr.put(o)
        }
        return JSONObject().put("version", 1).put("notes", arr).toString(2)
    }
}
