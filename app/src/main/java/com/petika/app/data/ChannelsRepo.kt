package com.petika.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Chunked, append-friendly channel storage. Each channel is `Channels/<id>/` with a
 * `meta.json` (ordered chunk list) and numbered chunk files. A send only ever rewrites
 * the newest chunk (bounded by [ChannelCodec.CHUNK_LIMIT_BYTES]), so cost per message is
 * constant regardless of channel age. All placement logic is in the pure [ChannelCodec];
 * this object is the SAF I/O + per-channel serialization + the StateFlow of channel metas.
 *
 * Write ordering is always chunk-file FIRST, `meta.json` SECOND (both atomic), so a crash
 * between them can only orphan a chunk file — cleaned by [reconcile] at startup — never
 * leave meta pointing at a missing file.
 */
object ChannelsRepo {

    const val FOLDER = "Channels"
    private fun path(channelId: String) = listOf(FOLDER, channelId)

    private val locks = ConcurrentHashMap<String, Mutex>()
    private fun lock(id: String): Mutex = locks.getOrPut(id) { Mutex() }

    private val _channels = MutableStateFlow<List<Channel>>(emptyList())
    val channels: StateFlow<List<Channel>> = _channels.asStateFlow()

    data class SearchHit(val id: String, val ts: String, val snippet: String)

    private fun nowIso(): String = LocalDateTime.now().withNano(0).toString()

    // ---------- load / reconcile ----------

    suspend fun loadChannels(context: Context) = withContext(Dispatchers.IO) {
        // Don't create Channels/ just to look — only reconcile/load if it already exists.
        val root = VaultJson.existingFolder(context, listOf(FOLDER)) ?: return@withContext
        val ids = root.listFiles().filter { it.isDirectory }.mapNotNull { it.name }
        val list = mutableListOf<Channel>()
        for (id in ids) {
            val meta = reconcileChannel(context, id) ?: continue
            list.add(meta)
        }
        _channels.value = list.sortedByDescending { it.lastMessageAt }
    }

    /** Startup GC: delete orphan chunk files (not in meta), drop dangling meta entries. */
    suspend fun reconcile(context: Context) = withContext(Dispatchers.IO) {
        val root = VaultJson.existingFolder(context, listOf(FOLDER)) ?: return@withContext
        root.listFiles().filter { it.isDirectory }.mapNotNull { it.name }.forEach { reconcileChannel(context, it) }
    }

    private suspend fun reconcileChannel(context: Context, id: String): Channel? = lock(id).withLock {
        val meta = getMeta(context, id) ?: return@withLock null
        val actual = VaultJson.listAt(context, path(id))
        val plan = ChannelCodec.reconcile(meta.chunks.map { it.file }, actual)
        plan.orphanFilesToDelete.forEach { VaultJson.deleteAt(context, path(id), it) }
        if (plan.orphanFilesToDelete.isNotEmpty()) {
            Log.i("ChannelsRepo", "reconcile $id: deleted ${plan.orphanFilesToDelete.size} orphan chunk(s)")
        }
        if (plan.danglingChunksToDrop.isNotEmpty()) {
            val fixed = meta.copy(chunks = meta.chunks.filter { it.file !in plan.danglingChunksToDrop })
            writeMeta(context, fixed)
            Log.w("ChannelsRepo", "reconcile $id: dropped ${plan.danglingChunksToDrop.size} dangling meta entry(ies)")
            fixed
        } else meta
    }

    // ---------- channel lifecycle ----------

    suspend fun createChannel(
        context: Context,
        name: String,
        icon: String = "chat",
        color: String = "#4DB6AC",
        description: String = ""
    ): Channel {
        val now = nowIso()
        val channel = Channel(name = name, icon = icon, color = color, description = description, created = now, lastMessageAt = now)
        lock(channel.id).withLock { writeMeta(context, channel) }
        _channels.value = (_channels.value + channel).sortedByDescending { it.lastMessageAt }
        return channel
    }

    // ---------- reads ----------

    suspend fun getMeta(context: Context, channelId: String): Channel? =
        VaultJson.loadAt(context, path(channelId), ChannelCodec.META_FILE, "Channels", null) {
            ChannelCodec.parseMeta(it)
        }

    suspend fun loadChunk(context: Context, channelId: String, file: String): List<ChannelMessage> =
        VaultJson.loadAt(context, path(channelId), file, "Channels", emptyList()) {
            ChannelCodec.parseChunk(it)
        }

    suspend fun loadNewestChunk(context: Context, channel: Channel): List<ChannelMessage> {
        val newest = channel.chunks.lastOrNull() ?: return emptyList()
        return loadChunk(context, channel.id, newest.file)
    }

    // ---------- send / edit / delete ----------

    suspend fun sendMessage(context: Context, channelId: String, message: ChannelMessage): Result<Channel> {
        if (message.text.toByteArray(Charsets.UTF_8).size > ChannelCodec.MESSAGE_MAX_BYTES) {
            return Result.failure(IllegalStateException("message_too_large"))
        }
        return lock(channelId).withLock {
            val meta = getMeta(context, channelId)
                ?: return@withLock Result.failure(IllegalStateException("channel_missing"))
            val newest = meta.chunks.lastOrNull()
            val current = if (newest == null) emptyList() else loadChunk(context, channelId, newest.file)

            val newMeta = if (newest == null || ChannelCodec.needsNewChunk(channelId, current, message)) {
                // Start a fresh chunk (also the single-oversized-message case).
                val num = meta.nextChunkNumber
                val file = ChannelCodec.chunkFileName(num)
                writeChunk(context, channelId, file, listOf(message))            // FIRST
                meta.copy(
                    chunks = meta.chunks + ChunkInfo(file, message.ts, message.ts, 1),
                    nextChunkNumber = num + 1,
                    lastMessageAt = message.ts
                )
            } else {
                // Append to the newest chunk.
                val updated = current + message
                writeChunk(context, channelId, newest.file, updated)            // FIRST
                val info = ChannelCodec.summarize(newest.file, updated)
                meta.copy(chunks = meta.chunks.dropLast(1) + info, lastMessageAt = message.ts)
            }
            writeMeta(context, newMeta)                                          // SECOND
            updateFlow(newMeta)
            Result.success(newMeta)
        }
    }

    suspend fun editMessage(context: Context, channelId: String, message: ChannelMessage) = editDelete(context, channelId, message.ts) { msgs ->
        msgs.map { if (it.id == message.id) message else it }
    }

    suspend fun deleteMessage(context: Context, channelId: String, messageId: String, ts: String) = editDelete(context, channelId, ts) { msgs ->
        msgs.filterNot { it.id == messageId }
    }

    private suspend fun editDelete(
        context: Context,
        channelId: String,
        ts: String,
        transform: (List<ChannelMessage>) -> List<ChannelMessage>
    ) {
        lock(channelId).withLock {
            val meta = getMeta(context, channelId) ?: return@withLock
            val idx = ChannelCodec.findChunkIndex(meta.chunks, ts)
            if (idx < 0) return@withLock
            val info = meta.chunks[idx]
            val remaining = transform(loadChunk(context, channelId, info.file))
            val newMeta = if (remaining.isEmpty()) {
                // Empty chunk: delete FILE first, then drop its meta entry (no renumbering).
                VaultJson.deleteAt(context, path(channelId), info.file)
                meta.copy(chunks = meta.chunks.filterIndexed { i, _ -> i != idx })
            } else {
                writeChunk(context, channelId, info.file, remaining)
                val summary = ChannelCodec.summarize(info.file, remaining)
                meta.copy(chunks = meta.chunks.mapIndexed { i, c -> if (i == idx) summary else c })
            }
            writeMeta(context, newMeta)
            updateFlow(newMeta)
        }
    }

    // ---------- search ----------

    /** Scan chunks newest→oldest, collecting hits; each chunk's messages are released after scanning. */
    suspend fun searchChannel(context: Context, channelId: String, query: String): List<SearchHit> =
        withContext(Dispatchers.IO) {
            val meta = getMeta(context, channelId) ?: return@withContext emptyList()
            val q = query.trim().lowercase(java.util.Locale.ROOT)
            if (q.isEmpty()) return@withContext emptyList()
            val hits = mutableListOf<SearchHit>()
            for (info in meta.chunks.asReversed()) {
                loadChunk(context, channelId, info.file).forEach { m ->
                    val idx = m.text.lowercase(java.util.Locale.ROOT).indexOf(q)
                    if (idx >= 0) hits.add(SearchHit(m.id, m.ts, snippet(m.text, idx, q.length)))
                }
            }
            hits
        }

    private fun snippet(text: String, at: Int, len: Int): String {
        val start = (at - 24).coerceAtLeast(0)
        val end = (at + len + 24).coerceAtMost(text.length)
        return (if (start > 0) "…" else "") + text.substring(start, end) + (if (end < text.length) "…" else "")
    }

    // ---------- internals ----------

    private suspend fun writeChunk(context: Context, channelId: String, file: String, messages: List<ChannelMessage>) {
        VaultJson.writeAtomicAt(context, path(channelId), file, ChannelCodec.serializeChunk(channelId, messages))
    }

    private suspend fun writeMeta(context: Context, meta: Channel) {
        VaultJson.writeAtomicAt(context, path(meta.id), ChannelCodec.META_FILE, ChannelCodec.serializeMeta(meta))
    }

    private fun updateFlow(meta: Channel) {
        _channels.value = (_channels.value.filterNot { it.id == meta.id } + meta)
            .sortedByDescending { it.lastMessageAt }
    }
}
