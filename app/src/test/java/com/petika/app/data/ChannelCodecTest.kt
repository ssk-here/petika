package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: chunked channel storage — pure placement, lookup, reconcile, migration.
 */
class ChannelCodecTest {

    private val cid = "channel-uuid"
    private fun msg(id: String, ts: String, text: String = "hi") =
        ChannelMessage(id = id, ts = ts, text = text)

    // ---------- meta round-trip ----------

    @Test
    fun meta_roundTrips() {
        val ch = Channel(
            id = "c1", name = "TripPlanner", icon = "flight", color = "#4DB6AC",
            description = "plan trips", created = "2026-07-09T14:30:00",
            lastMessageAt = "2026-07-09T18:02:11", pinnedMessageIds = listOf("m1"),
            chunks = listOf(ChunkInfo("0001.json", "2026-01-02T09:00:00", "2026-02-11T20:15:00", 412)),
            nextChunkNumber = 8
        )
        assertEquals(ch, ChannelCodec.parseMeta(ChannelCodec.serializeMeta(ch)))
    }

    @Test
    fun chunkFileName_isZeroPadded() {
        assertEquals("0001.json", ChannelCodec.chunkFileName(1))
        assertEquals("0042.json", ChannelCodec.chunkFileName(42))
    }

    // ---------- 1 MB boundary ----------

    @Test
    fun boundary_messageCrossingLimitStartsNewChunk() {
        val big = "x".repeat(600_000) // ~600 KB ASCII
        val current = listOf(msg("a", "2026-01-01T00:00:00", big))
        val incoming = msg("b", "2026-01-01T00:01:00", big)
        assertTrue(ChannelCodec.needsNewChunk(cid, current, incoming))         // 1.2 MB > 1 MB
        assertFalse(ChannelCodec.needsNewChunk(cid, current, msg("c", "t", "small")))
    }

    @Test
    fun boundary_emptyCurrentNeverForcesNewChunk() {
        // A single oversized message goes into a (new, over-limit) chunk of its own.
        assertFalse(ChannelCodec.needsNewChunk(cid, emptyList(), msg("z", "t", "y".repeat(3_000_000))))
    }

    @Test
    fun boundary_byteMeasurementIsUtf8NotCharCount() {
        val deva = "क".repeat(400_000) // 3 bytes/char in UTF-8 ≈ 1.2 MB, but only 400k chars
        val bytes = ChannelCodec.chunkBytes(cid, listOf(msg("a", "t", deva)))
        assertTrue("UTF-8 size must exceed char count", bytes > 1_000_000)
    }

    @Test
    fun split_singleOversizedMessageGetsItsOwnChunk() {
        val messages = listOf(
            msg("big", "2026-01-01T00:00:00", "y".repeat(3_000_000)),
            msg("small", "2026-01-01T00:01:00", "hi")
        )
        val chunks = ChannelCodec.splitIntoChunks(cid, messages)
        assertEquals(2, chunks.size)
        assertEquals(listOf("big"), chunks[0].map { it.id })
        assertTrue(ChannelCodec.chunkBytes(cid, chunks[0]) > ChannelCodec.CHUNK_LIMIT_BYTES)
    }

    @Test
    fun split_multipleChunksForOversizedHistory() {
        // Three ~600 KB messages → 3 chunks (each would-be-pair exceeds 1 MB).
        val messages = (1..3).map { msg("m$it", "2026-01-0${it}T00:00:00", "x".repeat(600_000)) }
        assertEquals(3, ChannelCodec.splitIntoChunks(cid, messages).size)
    }

    // ---------- chunk lookup ----------

    private val lookupChunks = listOf(
        ChunkInfo("0001.json", "2026-01-01T00:00:00", "2026-01-31T23:59:59", 100),
        ChunkInfo("0002.json", "2026-02-01T00:00:00", "2026-02-28T23:59:59", 100),
        ChunkInfo("0003.json", "2026-03-01T00:00:00", "2026-03-31T23:59:59", 100)
    )

    @Test
    fun findChunk_binarySearchHitsEdges() {
        assertEquals(0, ChannelCodec.findChunkIndex(lookupChunks, "2026-01-01T00:00:00")) // == firstTs
        assertEquals(0, ChannelCodec.findChunkIndex(lookupChunks, "2026-01-31T23:59:59")) // == lastTs
        assertEquals(1, ChannelCodec.findChunkIndex(lookupChunks, "2026-02-15T12:00:00"))
        assertEquals(2, ChannelCodec.findChunkIndex(lookupChunks, "2026-03-31T23:59:59"))
    }

    @Test
    fun findChunk_missReturnsMinusOne() {
        assertEquals(-1, ChannelCodec.findChunkIndex(lookupChunks, "2027-01-01T00:00:00"))
    }

    // ---------- empty-middle-chunk deletion + numbering invariant ----------

    @Test
    fun emptyMiddleChunkDeletion_dropsEntryKeepsNumbering() {
        val meta = Channel(
            id = "c", name = "n", created = "t", lastMessageAt = "t",
            chunks = listOf(
                ChunkInfo("0001.json", "a", "b", 5),
                ChunkInfo("0002.json", "c", "d", 3),
                ChunkInfo("0003.json", "e", "f", 5)
            ),
            nextChunkNumber = 4
        )
        // Deleting all of 0002 removes index 1 only; numbering is never reused.
        val after = meta.copy(chunks = meta.chunks.filterIndexed { i, _ -> i != 1 })
        assertEquals(listOf("0001.json", "0003.json"), after.chunks.map { it.file })
        assertEquals(4, after.nextChunkNumber)
        assertEquals("0004.json", ChannelCodec.chunkFileName(after.nextChunkNumber)) // next is 0004, not 0002
    }

    // ---------- reconcile ----------

    @Test
    fun reconcile_findsOrphanChunkFile() {
        val plan = ChannelCodec.reconcile(
            metaChunkFiles = listOf("0001.json", "0002.json"),
            actualFiles = listOf("meta.json", "0001.json", "0002.json", "0003.json") // 0003 orphan
        )
        assertEquals(listOf("0003.json"), plan.orphanFilesToDelete)
        assertTrue(plan.danglingChunksToDrop.isEmpty())
    }

    @Test
    fun reconcile_dropsDanglingMetaEntry() {
        val plan = ChannelCodec.reconcile(
            metaChunkFiles = listOf("0001.json", "0002.json"),
            actualFiles = listOf("meta.json", "0001.json") // 0002 missing on disk
        )
        assertEquals(listOf("0002.json"), plan.danglingChunksToDrop)
        assertTrue(plan.orphanFilesToDelete.isEmpty())
    }

    @Test
    fun reconcile_ignoresSidecarsAndMeta() {
        val plan = ChannelCodec.reconcile(
            metaChunkFiles = listOf("0001.json"),
            actualFiles = listOf("meta.json", "0001.json", "0001.json.tmp", "0002.json.corrupt-x")
        )
        assertTrue(plan.orphanFilesToDelete.isEmpty())
    }
}
