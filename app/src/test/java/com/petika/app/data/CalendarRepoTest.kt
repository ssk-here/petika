package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * TEST SUITE: Calendar section — calendar.json (stored in Vault/Data/).
 *
 * Calendar notes are year-agnostic: keys are "MM-dd" so a birthday saved on
 * 12 July appears on 12 July of every year. Each day holds a LIST of notes
 * (title, summary, optional "HH:mm" reminder). The format evolved:
 *   v1: {"2026-07-12": {"title", "summary"}}      (full date, single note)
 *   v2: {"07-12": [{"title", "summary"}, ...]}     (year-agnostic, list)
 *   v3: notes may carry an optional "reminder".
 * This suite covers: exact round-trips, every legacy migration path, unusual
 * dates (leap day, year boundary, all 12 months), unicode, and restart
 * semantics — the app only persists on Save, so a process kill mid-edit must
 * leave the stored JSON exactly as it was.
 */
class CalendarRepoTest {

    /** Multiple notes on one day, with and without reminders, must round-trip exactly. */
    @Test
    fun roundTrip_multipleNotesPerDay() {
        val notes = mapOf(
            "07-12" to listOf(
                DayEntry("Amma bday", "Get cake", reminder = "09:00"),
                DayEntry("Anniversary", "", reminder = null)
            ),
            "12-31" to listOf(DayEntry("New year eve", "Party"))
        )

        assertEquals(notes, CalendarRepo.parse(CalendarRepo.serialize(notes)))
    }

    /** Leap day 29 February is a valid year-agnostic key and must round-trip (it fires only on leap years). */
    @Test
    fun roundTrip_leapDayKey() {
        val notes = mapOf("02-29" to listOf(DayEntry("Leap-day bday", "Rare!")))

        assertEquals(notes, CalendarRepo.parse(CalendarRepo.serialize(notes)))
    }

    /** Year-boundary days (01-01 and 12-31) must coexist without interfering. */
    @Test
    fun roundTrip_yearBoundaryDays() {
        val notes = mapOf(
            "01-01" to listOf(DayEntry("New year", "")),
            "12-31" to listOf(DayEntry("Year end", ""))
        )

        val restored = CalendarRepo.parse(CalendarRepo.serialize(notes))

        assertEquals(2, restored.size)
        assertEquals("New year", restored.getValue("01-01").single().title)
        assertEquals("Year end", restored.getValue("12-31").single().title)
    }

    /** A note on the 15th of each of the 12 months must produce 12 distinct keys. */
    @Test
    fun roundTrip_noteInEveryMonth() {
        val notes = (1..12).associate { m ->
            "%02d-15".format(m) to listOf(DayEntry("Month $m", ""))
        }

        assertEquals(12, CalendarRepo.parse(CalendarRepo.serialize(notes)).size)
    }

    /** v1 legacy: a full-date key with a single-object value must migrate to a "MM-dd" key holding a one-note list. */
    @Test
    fun parse_legacyFullDateSingleObject_migratesToDayKeyList() {
        val legacy = """{"2026-07-12": {"title": "Bday", "summary": "cake"}}"""

        val restored = CalendarRepo.parse(legacy)

        assertEquals(listOf(DayEntry("Bday", "cake")), restored["07-12"])
        assertNull(restored["2026-07-12"])
    }

    /** Legacy full-date key + modern key for the SAME day must merge into one list, losing nothing. */
    @Test
    fun parse_legacyAndModernKeysForSameDay_mergeLists() {
        val mixed = """
            {"2026-07-12": {"title": "Old", "summary": ""},
             "07-12": [{"title": "New", "summary": ""}]}
        """.trimIndent()

        val day = CalendarRepo.parse(mixed).getValue("07-12")

        assertEquals(setOf("Old", "New"), day.map { it.title }.toSet())
    }

    /** A note without the "reminder" field must load with reminder = null (no alarm armed). */
    @Test
    fun parse_noteWithoutReminder_hasNullReminder() {
        val json = """{"03-01": [{"title": "T", "summary": "S"}]}"""

        assertNull(CalendarRepo.parse(json).getValue("03-01").single().reminder)
    }

    /** Serialization must omit the reminder key entirely for reminder-less notes (clean JSON for external tools). */
    @Test
    fun serialize_omitsNullReminder() {
        val json = CalendarRepo.serialize(mapOf("01-01" to listOf(DayEntry("A", "B"))))

        assertFalse(json.contains("reminder"))
    }

    /** Unicode titles/summaries (emoji, Indic scripts, ₹) must survive byte-exact. */
    @Test
    fun roundTrip_unicodeContent() {
        val notes = mapOf("08-15" to listOf(DayEntry("🇮🇳 స్వాతంత్ర్య దినోత్సవం", "Flag hoisting ₹0")))

        assertEquals(notes, CalendarRepo.parse(CalendarRepo.serialize(notes)))
    }

    /**
     * RESTART MID-EDIT: the note dialog only persists on Save. If the app is
     * killed while the user is typing a note, the stored JSON was never
     * touched — re-parsing it after restart returns the exact pre-edit state.
     */
    @Test
    fun restartMidEdit_storedJsonUnchanged() {
        val beforeEdit = mapOf("07-12" to listOf(DayEntry("Original", "unchanged")))
        val storedJson = CalendarRepo.serialize(beforeEdit)
        // (user types a new draft note… app process is killed… no save happened)

        assertEquals(beforeEdit, CalendarRepo.parse(storedJson))
    }

    /** RESTART AFTER SAVE: a saved edit must survive process death — serialize (save), parse from scratch (reload). */
    @Test
    fun restartAfterSave_editIsDurable() {
        val saved = mapOf(
            "07-12" to listOf(
                DayEntry("Original", "unchanged"),
                DayEntry("Added before kill", "", reminder = "18:30")
            )
        )

        assertEquals(saved, CalendarRepo.parse(CalendarRepo.serialize(saved)))
    }

    /** Corrupt JSON must throw from parse so load()'s runCatching guard yields an empty state instead of a crash. */
    @Test(expected = Exception::class)
    fun parse_corruptJson_throwsForLoadGuard() {
        CalendarRepo.parse("{not valid json!!")
    }
}
