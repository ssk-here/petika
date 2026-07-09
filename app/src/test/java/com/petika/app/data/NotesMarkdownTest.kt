package com.petika.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Notes markdown format (one .md per note) — frontmatter codec + slug.
 */
class NotesMarkdownTest {

    private val sample = Note(
        id = "550e8400-e29b-41d4-a716-446655440000",
        title = "Standup recap",
        body = "Milk\nEggs\nBread",
        color = "#C8E6C9",
        updated = "2026-07-09",
        voiceFile = "voice-550e8400.m4a",
        voiceName = "Standup recap"
    )

    @Test
    fun roundTrip_preservesAllFields() {
        val restored = NotesMarkdown.parse(
            NotesMarkdown.serialize(sample), fallbackUpdated = "1970-01-01", defaultColor = "#FFF9C4"
        )
        assertEquals(sample, restored)
    }

    /** Body is stored verbatim, including internal blank lines and markdown. */
    @Test
    fun roundTrip_preservesMultilineBodyVerbatim() {
        val note = sample.copy(body = "# Heading\n\n- a\n- b\n\nend", voiceFile = null)
        val restored = NotesMarkdown.parse(
            NotesMarkdown.serialize(note), fallbackUpdated = "x", defaultColor = "#FFF9C4"
        )
        assertEquals(note.body, restored.body)
    }

    /** The frontmatter block must be STRICT JSON (a JSON object is also valid YAML). */
    @Test
    fun frontmatter_isStrictJson() {
        val text = NotesMarkdown.serialize(sample)
        val fm = text.substringAfter("---\n").substringBefore("\n---")
        val json = JSONObject(fm) // throws if not valid JSON
        assertEquals(sample.id, json.getString("id"))
        assertEquals(sample.title, json.getString("title"))
        assertEquals(1, json.getInt("version"))
    }

    @Test
    fun serialize_omitsVoiceWhenAbsent() {
        val fm = NotesMarkdown.serialize(sample.copy(voiceFile = null))
            .substringAfter("---\n").substringBefore("\n---")
        assertTrue(!JSONObject(fm).has("voiceFile"))
    }

    /** Malformed/absent frontmatter → whole content becomes the body with a fresh id. */
    @Test
    fun parse_noFrontmatter_recoversAsBody() {
        val restored = NotesMarkdown.parse(
            "just some text\nno frontmatter here",
            fallbackId = "fresh-id", fallbackUpdated = "2026-07-01", defaultColor = "#FFF9C4"
        )
        assertEquals("just some text\nno frontmatter here", restored.body)
        assertEquals("fresh-id", restored.id)
        assertEquals("", restored.title)
        assertEquals("2026-07-01", restored.updated)
    }

    @Test
    fun parse_brokenJsonFrontmatter_recoversAsBody() {
        val content = "---\n{ not valid json\n---\nbody text"
        val restored = NotesMarkdown.parse(content, fallbackId = "id2", fallbackUpdated = "d", defaultColor = "#FFF9C4")
        assertEquals(content, restored.body) // treated entirely as body
    }

    // ---------- slug ----------

    @Test
    fun slug_basicTitle() {
        assertEquals("standup-recap", NotesMarkdown.slug("Standup recap"))
    }

    @Test
    fun slug_emptyTitle_fallsBackToNote() {
        assertEquals("note", NotesMarkdown.slug(""))
        assertEquals("note", NotesMarkdown.slug("   "))
    }

    @Test
    fun slug_unicodeTitle_fallsBackToNote() {
        // Devanagari has no ASCII alphanumerics → unslugifiable → "note".
        assertEquals("note", NotesMarkdown.slug("मेरी सूची"))
    }

    @Test
    fun slug_longTitleTruncatedAndTrimmed() {
        val slug = NotesMarkdown.slug("a".repeat(200))
        assertTrue(slug.length <= 40)
        assertTrue(!slug.startsWith("-") && !slug.endsWith("-"))
    }

    /** Same title, different ids → different files (no collision). */
    @Test
    fun fileName_identicalTitlesDifferByShortId() {
        val a = Note(id = "aaaaaaaa-1111", title = "Trip", body = "")
        val b = Note(id = "bbbbbbbb-2222", title = "Trip", body = "")
        val fa = NotesMarkdown.fileName(a)
        val fb = NotesMarkdown.fileName(b)
        assertTrue(fa != fb)
        assertTrue(fa.startsWith("trip-") && fa.endsWith(".md"))
    }
}
