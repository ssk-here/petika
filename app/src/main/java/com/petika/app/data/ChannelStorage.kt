package com.petika.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** A channel message. [ts] is an ISO-8601 local date-time string, sortable and comparable. */
enum class ChannelMessageType { TEXT, LINK, IMAGE, FILE }

data class ChannelMessage(
    val id: String = UUID.randomUUID().toString(),
    val ts: String,
    val type: ChannelMessageType = ChannelMessageType.TEXT,
    val text: String = "",
    val file: String? = null,   // stored attachment filename (image/file)
    val url: String? = null,    // for link messages
    val name: String? = null    // display name for a link/file
)

/** One chunk's summary in `meta.json`. firstTs/lastTs/count drive lookup + search short-circuiting. */
data class ChunkInfo(
    val file: String,
    val firstTs: String,
    val lastTs: String,
    val count: Int
)

/** A channel's metadata — the whole `meta.json`. The [chunks] list order IS the sequence. */
data class Channel(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val icon: String = "chat",
    val color: String = "#4DB6AC",
    val description: String = "",
    val created: String,
    val lastMessageAt: String,
    val archived: Boolean = false,
    val pinnedMessageIds: List<String> = emptyList(),
    val chunks: List<ChunkInfo> = emptyList(),
    val nextChunkNumber: Int = 1
)

/**
 * Pure codec + placement logic for the chunked channel store. All decisions here are
 * unit-tested; the SAF I/O lives in [ChannelsRepo].
 *
 * Layout: `Channels/<id>/meta.json` + `0001.json`, `0002.json`, … Chunk numbers come
 * from `nextChunkNumber`, monotonically increasing, NEVER reused — no renumbering, no
 * compaction. A new message appends to the newest chunk unless that would push the
 * chunk's serialized size over [CHUNK_LIMIT_BYTES], in which case a fresh chunk starts.
 */
object ChannelCodec {

    const val CHUNK_LIMIT_BYTES = 1_048_576          // 1 MB soft boundary for chunk growth
    const val MESSAGE_MAX_BYTES = 10 * 1024 * 1024   // 10 MB hard per-message cap
    const val META_FILE = "meta.json"

    fun chunkFileName(number: Int): String = String.format(Locale.US, "%04d.json", number)

    // ---------- meta.json ----------

    fun serializeMeta(ch: Channel): String {
        val chunks = JSONArray()
        ch.chunks.forEach { c ->
            chunks.put(
                JSONObject()
                    .put("file", c.file).put("firstTs", c.firstTs)
                    .put("lastTs", c.lastTs).put("count", c.count)
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("id", ch.id)
            .put("name", ch.name)
            .put("icon", ch.icon)
            .put("color", ch.color)
            .put("description", ch.description)
            .put("created", ch.created)
            .put("lastMessageAt", ch.lastMessageAt)
            .put("archived", ch.archived)
            .put("pinnedMessageIds", JSONArray(ch.pinnedMessageIds))
            .put("chunks", chunks)
            .put("nextChunkNumber", ch.nextChunkNumber)
            .toString(2)
    }

    fun parseMeta(text: String): Channel {
        val o = JSONObject(text)
        val chunks = mutableListOf<ChunkInfo>()
        val ca = o.optJSONArray("chunks") ?: JSONArray()
        for (i in 0 until ca.length()) {
            val c = ca.getJSONObject(i)
            chunks.add(ChunkInfo(c.getString("file"), c.getString("firstTs"), c.getString("lastTs"), c.getInt("count")))
        }
        val pinned = mutableListOf<String>()
        val pa = o.optJSONArray("pinnedMessageIds") ?: JSONArray()
        for (i in 0 until pa.length()) pinned.add(pa.getString(i))
        return Channel(
            id = o.getString("id"),
            name = o.optString("name"),
            icon = o.optString("icon", "chat"),
            color = o.optString("color", "#4DB6AC"),
            description = o.optString("description"),
            created = o.optString("created"),
            lastMessageAt = o.optString("lastMessageAt"),
            archived = o.optBoolean("archived", false),
            pinnedMessageIds = pinned,
            chunks = chunks,
            nextChunkNumber = o.optInt("nextChunkNumber", (chunks.size + 1))
        )
    }

    // ---------- chunk files ----------

    fun serializeChunk(channelId: String, messages: List<ChannelMessage>): String {
        val arr = JSONArray()
        messages.forEach { m ->
            val o = JSONObject()
                .put("id", m.id).put("ts", m.ts).put("type", m.type.name.lowercase(Locale.ROOT))
                .put("text", m.text)
            m.file?.let { o.put("file", it) }
            m.url?.let { o.put("url", it) }
            m.name?.let { o.put("name", it) }
            arr.put(o)
        }
        return JSONObject().put("version", 1).put("channelId", channelId).put("messages", arr).toString(2)
    }

    fun parseChunk(text: String): List<ChannelMessage> {
        val arr = JSONObject(text).optJSONArray("messages") ?: JSONArray()
        val list = mutableListOf<ChannelMessage>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val type = runCatching { ChannelMessageType.valueOf(o.optString("type", "text").uppercase(Locale.ROOT)) }
                .getOrDefault(ChannelMessageType.TEXT)
            list.add(
                ChannelMessage(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    ts = o.getString("ts"),
                    type = type,
                    text = o.optString("text"),
                    file = o.optString("file").ifBlank { null },
                    url = o.optString("url").ifBlank { null },
                    name = o.optString("name").ifBlank { null }
                )
            )
        }
        return list
    }

    /** UTF-8 byte size of the serialized chunk. */
    fun chunkBytes(channelId: String, messages: List<ChannelMessage>): Int =
        serializeChunk(channelId, messages).toByteArray(Charsets.UTF_8).size

    /**
     * True if [msg] must start a NEW chunk rather than append to [current] — i.e. the
     * current chunk is non-empty and adding [msg] would exceed [CHUNK_LIMIT_BYTES]. A
     * single message larger than the limit still goes to a chunk of its own (allowed to
     * exceed) — that is the empty-current case, which returns false.
     */
    fun needsNewChunk(channelId: String, current: List<ChannelMessage>, msg: ChannelMessage): Boolean {
        if (current.isEmpty()) return false
        return chunkBytes(channelId, current + msg) > CHUNK_LIMIT_BYTES
    }

    /** Binary search the ordered, non-overlapping chunk ranges for the chunk owning [ts]; -1 if none. */
    fun findChunkIndex(chunks: List<ChunkInfo>, ts: String): Int {
        var lo = 0
        var hi = chunks.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            val c = chunks[mid]
            when {
                ts < c.firstTs -> hi = mid - 1
                ts > c.lastTs -> lo = mid + 1
                else -> return mid
            }
        }
        return -1
    }

    /** Recompute a chunk's meta summary from its current messages. */
    fun summarize(file: String, messages: List<ChannelMessage>): ChunkInfo {
        val sorted = messages.sortedBy { it.ts }
        return ChunkInfo(file, sorted.first().ts, sorted.last().ts, sorted.size)
    }

    // ---------- reconcile (startup) ----------

    data class ReconcilePlan(val orphanFilesToDelete: List<String>, val danglingChunksToDrop: List<String>)

    /**
     * A crash between chunk-write and meta-update can leave an orphan chunk file not in
     * meta (delete it). The reverse — meta pointing at a missing file — must be impossible
     * by write ordering, but if seen, drop it from meta.
     */
    fun reconcile(metaChunkFiles: List<String>, actualFiles: List<String>): ReconcilePlan {
        val orphans = actualFiles.filter {
            it != META_FILE && it.endsWith(".json") && it !in metaChunkFiles && !AtomicJson.isSidecar(it)
        }
        val dangling = metaChunkFiles.filter { it !in actualFiles }
        return ReconcilePlan(orphans, dangling)
    }

    // ---------- migration: single-file channel → chunked ----------

    /** Split messages (any order) into ≤1 MB chunks in ts order; an oversized message gets its own chunk. */
    fun splitIntoChunks(channelId: String, messages: List<ChannelMessage>): List<List<ChannelMessage>> {
        val result = mutableListOf<List<ChannelMessage>>()
        var current = mutableListOf<ChannelMessage>()
        for (m in messages.sortedBy { it.ts }) {
            if (current.isNotEmpty() && chunkBytes(channelId, current + m) > CHUNK_LIMIT_BYTES) {
                result.add(current)
                current = mutableListOf()
            }
            current.add(m)
        }
        if (current.isNotEmpty()) result.add(current)
        return result
    }
}
