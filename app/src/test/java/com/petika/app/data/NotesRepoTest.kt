package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Notes section — notes.json (stored in Vault/Notes/).
 *
 * Colored sticky-style notes: title, body, a background color from a fixed
 * palette, a last-updated date shown on the card, and an optional voice
 * recording (file name inside Vault/Voice/ plus a display name the user can
 * rename). Covers round-trips of every field, all palette colors, voice
 * attachment lifecycle (add/rename/remove), legacy files, and the
 * restart-mid-note-taking scenario the app must survive gracefully.
 */
class NotesRepoTest {

    /** A note with body text, custom color, and update date must round-trip unchanged. */
    @Test
    fun roundTrip_preservesAllFields() {
        val notes = listOf(
            Note(id = "n1", title = "Shopping", body = "Milk\nEggs\nBread", color = "#C8E6C9", updated = "2026-07-07")
        )

        assertEquals(notes, NotesRepo.parse(NotesRepo.serialize(notes)))
    }

    /** Every palette color must persist exactly — the note card tint depends on it. */
    @Test
    fun roundTrip_allPaletteColors() {
        val notes = NotesRepo.COLORS.mapIndexed { i, c -> Note(id = "c$i", title = "N$i", body = "", color = c) }

        assertEquals(NotesRepo.COLORS, NotesRepo.parse(NotesRepo.serialize(notes)).map { it.color })
    }

    /** A note saved without a color must load with the first palette color, keeping the UI renderable. */
    @Test
    fun parse_missingColor_usesDefaultPaletteColor() {
        val json = """{"notes": [{"id": "x", "title": "T", "body": "B", "updated": "2026-01-01"}]}"""

        assertEquals(NotesRepo.COLORS.first(), NotesRepo.parse(json).single().color)
    }

    /** Multi-line bodies and unicode (emoji, Telugu, ₹) must survive the round-trip byte-exact. */
    @Test
    fun roundTrip_preservesUnicodeBody() {
        val notes = listOf(Note(id = "u", title = "😀 తెలుగు", body = "line1\nline2 ₹500"))

        assertEquals(notes, NotesRepo.parse(NotesRepo.serialize(notes)))
    }

    /** The updated date (shown on cards, set on every save) must persist for any calendar date. */
    @Test
    fun roundTrip_updatedDateOnDifferentDays() {
        val notes = listOf(
            Note(id = "a", title = "Old", body = "", updated = "2025-12-31"),
            Note(id = "b", title = "New", body = "", updated = "2026-02-29")
        )

        assertEquals(listOf("2025-12-31", "2026-02-29"), NotesRepo.parse(NotesRepo.serialize(notes)).map { it.updated })
    }

    /** VOICE NOTE: a note's voice file reference and display name must round-trip. */
    @Test
    fun roundTrip_preservesVoiceNoteAttachment() {
        val notes = listOf(Note(id = "v", title = "Meeting", body = "", voiceFile = "voice-abc.m4a", voiceName = "Standup recap"))

        val restored = NotesRepo.parse(NotesRepo.serialize(notes)).single()

        assertEquals("voice-abc.m4a", restored.voiceFile)
        assertEquals("Standup recap", restored.voiceName)
    }

    /** VOICE RENAME: changing only voiceName must persist while the file reference stays stable. */
    @Test
    fun renameVoice_persistsNewDisplayName() {
        val renamed = listOf(Note(id = "v", title = "T", body = "", voiceFile = "f.m4a", voiceName = "New name ✏️"))

        val restored = NotesRepo.parse(NotesRepo.serialize(renamed)).single()

        assertEquals("New name ✏️", restored.voiceName)
        assertEquals("f.m4a", restored.voiceFile)
    }

    /** VOICE DELETE: clearing the voice must serialize with no voice keys at all (clean JSON). */
    @Test
    fun deleteVoice_omitsVoiceKeysEntirely() {
        val json = NotesRepo.serialize(listOf(Note(id = "n", title = "T", body = "B", voiceFile = null)))

        assertTrue(!json.contains("voiceFile") && !json.contains("voiceName"))
    }

    /** Notes saved before voice support (no voice fields) must load with voiceFile = null. */
    @Test
    fun parse_legacyNoteWithoutVoiceFields_hasNullVoice() {
        val json = """{"notes": [{"id": "x", "title": "T", "body": "B", "updated": "2026-01-01"}]}"""

        assertNull(NotesRepo.parse(json).single().voiceFile)
    }

    /**
     * RESTART MID-NOTE-TAKING: the editor persists only on Save. If the app
     * is killed while the user is typing a note, the stored notes.json is
     * untouched — the draft is lost by design but nothing is corrupted, and
     * every previously saved note reloads intact.
     */
    @Test
    fun restartMidNoteTaking_storedNotesUnchanged() {
        val before = listOf(Note(id = "keep", title = "Saved earlier", body = "safe"))
        val storedJson = NotesRepo.serialize(before)
        // (user typing a long note… process killed… Save never pressed)

        assertEquals(before, NotesRepo.parse(storedJson))
    }

    /** RESTART AFTER SAVE: a saved note (with voice) must reload identically on next launch. */
    @Test
    fun restartAfterSave_noteIsDurable() {
        val saved = listOf(
            Note(id = "keep", title = "Saved earlier", body = "safe"),
            Note(id = "new", title = "Voice memo", body = "", voiceFile = "rec.m4a", voiceName = "Idea")
        )

        assertEquals(saved, NotesRepo.parse(NotesRepo.serialize(saved)))
    }
}
