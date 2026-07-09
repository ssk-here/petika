package com.petika.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Attachment kinds a memory can hold. */
enum class AttachmentType { PHOTO, VIDEO, VOICE, FILE, NOTE }

/**
 * One attachment. For [AttachmentType.NOTE] the text lives inline in [text];
 * all other kinds reference a file (stored in Vault/Memories/) via [file].
 */
data class Attachment(
    val type: AttachmentType,
    val name: String,
    val file: String? = null,
    val text: String? = null
)

data class Memory(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val date: String, // ISO yyyy-MM-dd, auto-filled with today at creation
    val tags: List<String> = emptyList(),
    val attachments: List<Attachment> = emptyList()
)

/**
 * Memories — life events on a timeline (vacations, birthdays, first salary…).
 * Stored completely offline in Vault/Memories/: the index in memories.json,
 * attachment files (photos, videos, voice recordings, imports) alongside it,
 * each prefixed with its memory id.
 */
object MemoriesRepo {

    private const val FOLDER = VaultBootstrap.MEMORIES_FOLDER
    private const val FILE = "memories.json"

    private var loaded = false
    private val _memories = MutableStateFlow<List<Memory>>(emptyList())
    val memories: StateFlow<List<Memory>> = _memories.asStateFlow()

    suspend fun load(context: Context) {
        _memories.value = VaultJson.loadIn(
            context, FOLDER, FILE, "Memories", emptyList()
        ) { parse(it) }
        loaded = true
    }

    suspend fun update(context: Context, transform: (List<Memory>) -> List<Memory>) {
        if (!loaded) load(context)
        _memories.value = transform(_memories.value)
        VaultJson.writeIn(context, FOLDER, FILE, serialize(_memories.value))
    }

    /** Copy a picked content URI into Vault/Memories/, returns the stored file name. */
    suspend fun importUri(
        context: Context,
        memoryId: String,
        source: Uri
    ): String? = withContext(Dispatchers.IO) {
        val dir = VaultJson.subFolder(context, FOLDER) ?: return@withContext null
        val resolver = context.contentResolver
        val displayName = DocumentFile.fromSingleUri(context, source)?.name ?: "file"
        val stored = uniqueName(dir, "${memoryId.take(8)}-$displayName")
        val mime = resolver.getType(source) ?: "application/octet-stream"
        val target = dir.createFile(mime, stored) ?: return@withContext null
        resolver.openInputStream(source)?.use { input ->
            resolver.openOutputStream(target.uri)?.use { output -> input.copyTo(output) }
        }
        target.name
    }

    /** Move a locally recorded voice file (from cache) into Vault/Memories/. */
    suspend fun importLocalFile(
        context: Context,
        memoryId: String,
        local: File,
        mime: String
    ): String? = withContext(Dispatchers.IO) {
        val dir = VaultJson.subFolder(context, FOLDER) ?: return@withContext null
        val stored = uniqueName(dir, "${memoryId.take(8)}-${local.name}")
        val target = dir.createFile(mime, stored) ?: return@withContext null
        local.inputStream().use { input ->
            context.contentResolver.openOutputStream(target.uri)?.use { out ->
                input.copyTo(out)
            }
        }
        local.delete()
        target.name
    }

    /**
     * Startup GC (P2-10): delete files in Memories/ that no memory references and
     * that are older than [olderThanMillis] (default 24h, so a just-imported file
     * mid-edit is never swept). memories.json and the crash-safety sidecars are kept.
     */
    suspend fun reconcileOrphans(
        context: Context,
        olderThanMillis: Long = 24L * 60 * 60 * 1000
    ) = withContext(Dispatchers.IO) {
        load(context)                                   // ensure the index reflects disk
        val dir = VaultJson.subFolder(context, FOLDER) ?: return@withContext
        val referenced = _memories.value
            .flatMap { m -> m.attachments.mapNotNull { it.file } }
            .toSet()
        val now = System.currentTimeMillis()
        dir.listFiles().forEach { f ->
            val name = f.name ?: return@forEach
            if (f.isDirectory || name == FILE || AtomicJson.isSidecar(name)) return@forEach
            if (name !in referenced) {
                val modified = f.lastModified()
                if (modified in 1 until (now - olderThanMillis)) f.delete()
            }
        }
    }

    /** Avoid collisions when two attachments share a name (P2-9): file.jpg → file-1.jpg. */
    private fun uniqueName(dir: DocumentFile, base: String): String {
        if (dir.findFile(base) == null) return base
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        var i = 1
        while (dir.findFile("$stem-$i$ext") != null) i++
        return "$stem-$i$ext"
    }

    /** Resolve a stored attachment file to a content URI for viewing/playback. */
    suspend fun fileUri(context: Context, fileName: String): Uri? =
        VaultJson.subFolder(context, FOLDER)?.findFile(fileName)?.uri

    suspend fun deleteAttachmentFile(context: Context, fileName: String) {
        withContext(Dispatchers.IO) {
            VaultJson.subFolder(context, FOLDER)?.findFile(fileName)?.delete()
        }
    }

    /** Delete a memory and every file it owns. */
    suspend fun deleteMemory(context: Context, memory: Memory) {
        memory.attachments.forEach { att ->
            att.file?.let { deleteAttachmentFile(context, it) }
        }
        update(context) { list -> list.filter { it.id != memory.id } }
    }

    // ---------- JSON codec (internal for unit tests) ----------

    internal fun parse(text: String): List<Memory> {
        val arr = JSONObject(text).optJSONArray("memories") ?: JSONArray()
        val list = mutableListOf<Memory>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val tags = mutableListOf<String>()
            val ta = o.optJSONArray("tags") ?: JSONArray()
            for (j in 0 until ta.length()) tags.add(ta.getString(j))
            val atts = mutableListOf<Attachment>()
            val aa = o.optJSONArray("attachments") ?: JSONArray()
            for (j in 0 until aa.length()) {
                val a = aa.getJSONObject(j)
                val type = runCatching {
                    AttachmentType.valueOf(a.getString("type").uppercase())
                }.getOrDefault(AttachmentType.FILE)
                atts.add(
                    Attachment(
                        type = type,
                        name = a.optString("name"),
                        file = a.optString("file").ifBlank { null },
                        text = a.optString("text").ifBlank { null }
                    )
                )
            }
            list.add(
                Memory(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    title = o.optString("title"),
                    description = o.optString("description"),
                    date = o.getString("date"),
                    tags = tags,
                    attachments = atts
                )
            )
        }
        return list
    }

    internal fun serialize(list: List<Memory>): String {
        val arr = JSONArray()
        list.forEach { m ->
            val atts = JSONArray()
            m.attachments.forEach { a ->
                val o = JSONObject()
                    .put("type", a.type.name.lowercase())
                    .put("name", a.name)
                a.file?.let { o.put("file", it) }
                a.text?.let { o.put("text", it) }
                atts.put(o)
            }
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("title", m.title)
                    .put("description", m.description)
                    .put("date", m.date)
                    .put("tags", JSONArray(m.tags))
                    .put("attachments", atts)
            )
        }
        return JSONObject().put("version", 1).put("memories", arr).toString(2)
    }
}
