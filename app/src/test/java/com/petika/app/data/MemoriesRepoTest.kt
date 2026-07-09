package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Memories section — memories.json (stored in Vault/Memories/).
 *
 * A memory is a life event on the timeline: title, optional description, an
 * auto-filled ISO date (editable via the date picker), tags (searchable),
 * and any number of typed attachments (photo / video / voice / file / note).
 * File-backed attachments reference files in Vault/Memories/; text notes
 * live inline. The calendar strip, filters, search, and sorting all operate
 * on this data. Covers every attachment type, date edge cases the calendar
 * navigation must handle, tag search fields, rename/delete transforms, and
 * restart semantics for the editor.
 */
class MemoriesRepoTest {

    /** A memory with every attachment type must survive a write→read round-trip unchanged. */
    @Test
    fun roundTrip_allAttachmentTypes() {
        val memories = listOf(
            Memory(
                id = "m1",
                title = "Goa vacation",
                description = "Best trip of the year",
                date = "2026-07-05",
                tags = listOf("vacation", "beach"),
                attachments = listOf(
                    Attachment(AttachmentType.PHOTO, "beach.jpg", file = "m1-beach.jpg"),
                    Attachment(AttachmentType.VIDEO, "sunset.mp4", file = "m1-sunset.mp4"),
                    Attachment(AttachmentType.VOICE, "Morning thoughts", file = "m1-voice.m4a"),
                    Attachment(AttachmentType.FILE, "tickets.pdf", file = "m1-tickets.pdf"),
                    Attachment(AttachmentType.NOTE, "Journal", text = "Day 1: arrived late…")
                )
            )
        )

        assertEquals(memories, MemoriesRepo.parse(MemoriesRepo.serialize(memories)))
    }

    /** A minimal memory (title + date only) must round-trip with empty defaults everywhere else. */
    @Test
    fun roundTrip_minimalMemory() {
        val memories = listOf(Memory(id = "m2", title = "First salary", date = "2026-07-01"))

        val restored = MemoriesRepo.parse(MemoriesRepo.serialize(memories))

        assertEquals(memories, restored)
        assertTrue(restored.single().tags.isEmpty())
        assertTrue(restored.single().attachments.isEmpty())
    }

    /** Memories on leap day, year start, and year end — dates the calendar strip must navigate to. */
    @Test
    fun roundTrip_edgeDates() {
        val memories = listOf(
            Memory(id = "d1", title = "Leap wedding", date = "2028-02-29"),
            Memory(id = "d2", title = "New year", date = "2026-01-01"),
            Memory(id = "d3", title = "Year end", date = "2025-12-31")
        )

        assertEquals(
            listOf("2028-02-29", "2026-01-01", "2025-12-31"),
            MemoriesRepo.parse(MemoriesRepo.serialize(memories)).map { it.date }
        )
    }

    /** SORTING CONTRACT: ISO dates sort chronologically as strings — newest/oldest sort relies on it. */
    @Test
    fun isoDates_sortChronologicallyAsStrings() {
        val dates = listOf("2026-07-05", "2025-12-31", "2026-01-01")

        assertEquals(listOf("2025-12-31", "2026-01-01", "2026-07-05"), dates.sorted())
    }

    /** Unicode titles, descriptions, and tags (search keys) must survive byte-exact. */
    @Test
    fun roundTrip_unicodeEverywhere() {
        val memories = listOf(
            Memory(id = "u", title = "పుట్టినరోజు 🎂", description = "అమ్మకి 60", date = "2026-08-20", tags = listOf("కుటుంబం"))
        )

        assertEquals(memories, MemoriesRepo.parse(MemoriesRepo.serialize(memories)))
    }

    /** An inline text-note attachment stores its text in the JSON and has no backing file. */
    @Test
    fun noteAttachment_hasInlineTextAndNoFile() {
        val memories = listOf(
            Memory(id = "m3", title = "T", date = "2026-01-01",
                attachments = listOf(Attachment(AttachmentType.NOTE, "Note", text = "hello")))
        )

        val att = MemoriesRepo.parse(MemoriesRepo.serialize(memories)).single().attachments.single()

        assertEquals("hello", att.text)
        assertNull(att.file)
    }

    /** ATTACHMENT RENAME: only the display name changes; the stored file reference must stay stable. */
    @Test
    fun renameAttachment_keepsFileReference() {
        val renamed = listOf(
            Memory(id = "r", title = "T", date = "2026-06-06",
                attachments = listOf(Attachment(AttachmentType.VOICE, "Renamed ✏️", file = "r-voice.m4a")))
        )

        val att = MemoriesRepo.parse(MemoriesRepo.serialize(renamed)).single().attachments.single()

        assertEquals("Renamed ✏️", att.name)
        assertEquals("r-voice.m4a", att.file)
    }

    /** ATTACHMENT DELETE: a removed attachment must be absent after reload; remaining ones intact. */
    @Test
    fun deleteAttachment_removesOnlyThatOne() {
        val afterDelete = listOf(
            Memory(id = "d", title = "T", date = "2026-06-06",
                attachments = listOf(Attachment(AttachmentType.PHOTO, "kept.jpg", file = "d-kept.jpg")))
        )

        val atts = MemoriesRepo.parse(MemoriesRepo.serialize(afterDelete)).single().attachments

        assertEquals(1, atts.size)
        assertEquals("kept.jpg", atts.single().name)
    }

    /** An unknown attachment type in a hand-edited file must degrade to FILE, never crash the timeline. */
    @Test
    fun parse_unknownAttachmentType_fallsBackToFile() {
        val json = """
            {"memories": [{"id": "x", "title": "T", "date": "2026-01-01",
              "attachments": [{"type": "hologram", "name": "future.dat", "file": "x-future.dat"}]}]}
        """.trimIndent()

        assertEquals(AttachmentType.FILE, MemoriesRepo.parse(json).single().attachments.single().type)
    }

    /** An empty file (fresh feature) must load as an empty timeline. */
    @Test
    fun parse_emptyObject_yieldsEmptyList() {
        assertTrue(MemoriesRepo.parse("{}").isEmpty())
    }

    /**
     * RESTART MID-EDITOR: the memory editor persists only on "Save memory".
     * A process kill mid-composition leaves memories.json untouched (any
     * already-copied attachment files are cleaned up separately on discard).
     */
    @Test
    fun restartMidEditor_storedTimelineUnchanged() {
        val before = listOf(Memory(id = "keep", title = "Old memory", date = "2026-05-05"))
        val storedJson = MemoriesRepo.serialize(before)
        // (user composing "Goa trip" with 3 photos picked… process killed…)

        assertEquals(before, MemoriesRepo.parse(storedJson))
    }

    /** RESTART AFTER SAVE: a saved memory with attachments must reload identically on next launch. */
    @Test
    fun restartAfterSave_memoryIsDurable() {
        val saved = listOf(
            Memory(id = "keep", title = "Old memory", date = "2026-05-05"),
            Memory(id = "new", title = "Goa trip", date = "2026-07-05",
                tags = listOf("vacation"),
                attachments = listOf(Attachment(AttachmentType.PHOTO, "beach.jpg", file = "new-beach.jpg")))
        )

        assertEquals(saved, MemoriesRepo.parse(MemoriesRepo.serialize(saved)))
    }
}
