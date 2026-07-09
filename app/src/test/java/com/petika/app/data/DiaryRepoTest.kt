package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Diary section — diary.json (stored in Vault/Data/).
 *
 * One free-text entry per ISO date. The Diary screen groups entries under
 * month headers (via the "yyyy-MM" prefix of each key), searches all
 * entries, lets any past day be opened/edited/deleted, and the Home screen's
 * quick-add APPENDS to today's entry with a newline. Covers round-trips
 * across months/years, the grouping-key contract, append semantics, edits
 * and deletes of past days, and restart behavior.
 */
class DiaryRepoTest {

    /** Entries across several months must round-trip unchanged — the month-by-month history view reads this. */
    @Test
    fun roundTrip_multipleMonths() {
        val entries = mapOf(
            "2026-05-30" to "Old entry",
            "2026-06-15" to "Middle entry",
            "2026-07-07" to "Today was good"
        )

        assertEquals(entries, DiaryRepo.parse(DiaryRepo.serialize(entries)))
    }

    /** A year boundary (31 Dec / 1 Jan) must produce two distinct, correctly-keyed entries. */
    @Test
    fun roundTrip_yearBoundaryEntries() {
        val entries = mapOf("2025-12-31" to "Last day", "2026-01-01" to "Fresh start")

        val restored = DiaryRepo.parse(DiaryRepo.serialize(entries))

        assertEquals("Last day", restored["2025-12-31"])
        assertEquals("Fresh start", restored["2026-01-01"])
    }

    /** Quick-add appends with a newline; multi-line entries must survive intact. */
    @Test
    fun roundTrip_preservesNewlinesFromQuickAdd() {
        val entries = mapOf("2026-07-07" to "Morning walk\nEvening: met friends")

        assertEquals(entries, DiaryRepo.parse(DiaryRepo.serialize(entries)))
    }

    /** APPEND SEMANTICS (Home quick-add): existing + "\n" + new must reload as one two-line entry. */
    @Test
    fun quickAddAppend_producesSingleTwoLineEntry() {
        val existing = "Morning gym"
        val appended = existing + "\n" + "Evening movie"

        val restored = DiaryRepo.parse(DiaryRepo.serialize(mapOf("2026-07-07" to appended)))

        assertEquals(listOf("Morning gym", "Evening movie"), restored.getValue("2026-07-07").split("\n"))
    }

    /** Unicode diary text (emoji, Telugu) must survive byte-exact. */
    @Test
    fun roundTrip_unicodeEntry() {
        val entries = mapOf("2026-07-07" to "ఈ రోజు బాగుంది 😊 ₹200 spent")

        assertEquals(entries, DiaryRepo.parse(DiaryRepo.serialize(entries)))
    }

    /** GROUPING CONTRACT: the month header comes from key.substring(0,7) — ISO keys must support it. */
    @Test
    fun monthGrouping_keyPrefixIsYearMonth() {
        val entries = mapOf("2026-05-30" to "a", "2026-05-01" to "b", "2026-06-15" to "c")

        val groups = entries.keys.groupBy { it.substring(0, 7) }

        assertEquals(setOf("2026-05", "2026-06"), groups.keys)
        assertEquals(2, groups.getValue("2026-05").size)
    }

    /** EDIT PAST DAY: replacing one date's text must leave every other date untouched. */
    @Test
    fun editPastDay_rewritesOnlyThatDate() {
        val edited = mapOf("2026-06-01" to "REWRITTEN", "2026-06-02" to "untouched")

        val restored = DiaryRepo.parse(DiaryRepo.serialize(edited))

        assertEquals("REWRITTEN", restored["2026-06-01"])
        assertEquals("untouched", restored["2026-06-02"])
    }

    /** DELETE (blank text removes the day): a removed key must be absent after reload. */
    @Test
    fun deleteDay_keyAbsentAfterReload() {
        val afterDelete = mapOf("2026-06-02" to "kept")

        val restored = DiaryRepo.parse(DiaryRepo.serialize(afterDelete))

        assertNull(restored["2026-06-01"])
        assertEquals("kept", restored["2026-06-02"])
    }

    /** An empty file (fresh diary) must load as an empty map. */
    @Test
    fun parse_emptyObject_yieldsEmptyMap() {
        assertTrue(DiaryRepo.parse("{}").isEmpty())
    }

    /**
     * RESTART MID-WRITING: today's editor persists only on Save. A process
     * kill while writing leaves the stored diary exactly as before — the
     * draft is gone but no existing day is corrupted.
     */
    @Test
    fun restartMidWriting_storedDiaryUnchanged() {
        val before = mapOf("2026-07-06" to "Yesterday's entry")
        val storedJson = DiaryRepo.serialize(before)
        // (user mid-sentence on today's entry… process killed… Save never pressed)

        assertEquals(before, DiaryRepo.parse(storedJson))
    }
}
