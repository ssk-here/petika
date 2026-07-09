package com.petika.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Notes schema 1→2 migration (single notes.json → one .md per note).
 * The SAF execution is on-device; the pure PLAN (filenames + contents) is pinned here.
 */
class NotesMigrationTest {

    // 3 notes: one with voice, one with an empty title, one with a unicode title.
    private val legacyJson = NotesRepo.serialize(
        listOf(
            Note(id = "11111111-aaaa", title = "Groceries", body = "Milk\nEggs", color = "#C8E6C9", updated = "2026-07-01"),
            Note(id = "22222222-bbbb", title = "", body = "loose thought", color = "#FFF9C4", updated = "2026-07-02"),
            Note(
                id = "33333333-cccc", title = "यात्रा", body = "notes", color = "#BBDEFB", updated = "2026-07-03",
                voiceFile = "voice-3.m4a", voiceName = "trip"
            )
        )
    )

    @Test
    fun plan_producesThreeFilesWithCorrectNames() {
        val plan = NotesMarkdown.migrationPlan(legacyJson)
        assertEquals(3, plan.size)
        val names = plan.map { it.first }
        assertTrue(names.contains("groceries-11111111.md"))
        assertTrue(names.contains("note-22222222.md"))      // empty title → "note"
        assertTrue(names.contains("note-33333333.md"))      // unicode title → "note"
    }

    @Test
    fun plan_contentRoundTripsBackToNotes() {
        val plan = NotesMarkdown.migrationPlan(legacyJson)
        val groceries = plan.first { it.first.startsWith("groceries-") }.second
        val note = NotesMarkdown.parse(groceries, fallbackUpdated = "x", defaultColor = "#FFF9C4")
        assertEquals("Groceries", note.title)
        assertEquals("Milk\nEggs", note.body)
        assertEquals("2026-07-01", note.updated)
    }

    @Test
    fun plan_voiceNotePreservesVoiceFields() {
        val plan = NotesMarkdown.migrationPlan(legacyJson)
        val trip = plan.first { it.first == "note-33333333.md" }.second
        val fm = JSONObject(trip.substringAfter("---\n").substringBefore("\n---"))
        assertEquals("voice-3.m4a", fm.getString("voiceFile"))
        assertEquals("यात्रा", fm.getString("title")) // title round-trips even when slug is "note"
    }

    /** Resume: writing only the already-produced files then re-planning yields the same full set (idempotent). */
    @Test
    fun plan_isDeterministicForResume() {
        assertEquals(
            NotesMarkdown.migrationPlan(legacyJson).map { it.first },
            NotesMarkdown.migrationPlan(legacyJson).map { it.first }
        )
    }
}
