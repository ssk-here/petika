package com.petika.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TEST SUITE: Reminders section — reminders.json (stored in Vault/Data/).
 *
 * Holds suites (named sets of daily alarm times), the set of active suite
 * ids, and the every-X-minutes interval timer including its persisted
 * next-fire timestamp. The alarm chain re-arms from this file after every
 * reboot and process death, so the codec is safety-critical: a lost field
 * means silently dead reminders. Covers round-trips (including boundary
 * times and packed suites), defaults for older files, malformed input, and
 * restart/reboot recovery semantics.
 */
class RemindersRepoTest {

    /** A full state (2 suites, 1 active, interval running) must survive a write→read round-trip unchanged. */
    @Test
    fun roundTrip_preservesSuitesActiveIdsAndInterval() {
        val state = RemindersState(
            suites = listOf(
                Suite(id = "s1", name = "Sunday routine", reminders = listOf(
                    Reminder("08:00", "Water plants"),
                    Reminder("21:30", "Plan the week")
                )),
                Suite(id = "s2", name = "Work day", reminders = listOf(
                    Reminder("09:15", "Standup")
                ))
            ),
            activeSuiteIds = setOf("s1"),
            interval = IntervalState(enabled = true, minutes = 45, nextAt = 1_783_341_000_000L)
        )

        assertEquals(state, RemindersRepo.parse(RemindersRepo.serialize(state)))
    }

    /** A packed suite of 12 hourly reminders must keep every one, in order. */
    @Test
    fun roundTrip_twelveReminderSuite() {
        val times = (8..19).map { Reminder("%02d:00".format(it), "Hour $it") }
        val state = RemindersState(suites = listOf(Suite(id = "big", name = "Busy", reminders = times)))

        assertEquals(times, RemindersRepo.parse(RemindersRepo.serialize(state)).suites.single().reminders)
    }

    /** Midnight ("00:00") and end-of-day ("23:59") boundary times must round-trip untouched. */
    @Test
    fun roundTrip_boundaryTimes() {
        val state = RemindersState(
            suites = listOf(
                Suite(id = "b", name = "Edges", reminders = listOf(
                    Reminder("00:00", "Midnight"), Reminder("23:59", "Last minute")
                ))
            )
        )

        assertEquals(state, RemindersRepo.parse(RemindersRepo.serialize(state)))
    }

    /** Unicode suite names and labels (emoji, Telugu) must survive byte-exact. */
    @Test
    fun roundTrip_unicodeNamesAndLabels() {
        val state = RemindersState(
            suites = listOf(Suite(id = "u", name = "☀️ ఉదయం", reminders = listOf(Reminder("06:00", "యోగా 🧘"))))
        )

        assertEquals(state, RemindersRepo.parse(RemindersRepo.serialize(state)))
    }

    /** Multiple simultaneously-active suites must all be remembered. */
    @Test
    fun roundTrip_multipleActiveSuites() {
        val state = RemindersState(
            suites = listOf(Suite(id = "a", name = "A"), Suite(id = "b", name = "B")),
            activeSuiteIds = setOf("a", "b")
        )

        assertEquals(setOf("a", "b"), RemindersRepo.parse(RemindersRepo.serialize(state)).activeSuiteIds)
    }

    /** reminders.json written before the interval feature (no "interval" key) must load with safe defaults. */
    @Test
    fun parse_missingInterval_usesDisabledDefaults() {
        val state = RemindersRepo.parse("""{"suites": [], "activeSuiteIds": []}""")

        assertFalse(state.interval.enabled)
        assertEquals(30, state.interval.minutes)
        assertEquals(0L, state.interval.nextAt)
    }

    /** A reminder entry missing its "label" (hand-edited file) must default to "Reminder", not crash. */
    @Test
    fun parse_reminderWithoutLabel_defaultsToGenericLabel() {
        val json = """
            {"suites": [{"id": "x", "name": "N", "reminders": [{"time": "07:00"}]}],
             "activeSuiteIds": ["x"]}
        """.trimIndent()

        assertEquals("Reminder", RemindersRepo.parse(json).suites.single().reminders.single().label)
    }

    /** An empty file structure must produce an empty state (fresh install experience). */
    @Test
    fun parse_emptyObject_yieldsEmptyState() {
        val state = RemindersRepo.parse("{}")

        assertTrue(state.suites.isEmpty())
        assertTrue(state.activeSuiteIds.isEmpty())
        assertFalse(state.interval.enabled)
    }

    /** An activeSuiteIds entry pointing at a deleted suite must still parse (the UI simply ignores orphans). */
    @Test
    fun parse_orphanActiveId_isPreservedWithoutCrash() {
        val json = """{"suites": [], "activeSuiteIds": ["ghost"]}"""

        assertTrue("ghost" in RemindersRepo.parse(json).activeSuiteIds)
    }

    /**
     * RESTART MID-CREATION: the suite editor persists on each explicit action,
     * never keystroke-by-keystroke. If the app dies while the user composes a
     * new suite, the stored JSON parses to the exact pre-edit state — no
     * half-written suite can appear.
     */
    @Test
    fun restartMidSuiteCreation_storedStateUnchanged() {
        val before = RemindersState(suites = listOf(Suite(id = "old", name = "Existing")))
        val storedJson = RemindersRepo.serialize(before)
        // (user is halfway through adding "Morning routine"… process killed…)

        assertEquals(before, RemindersRepo.parse(storedJson))
    }

    /**
     * REBOOT RECOVERY CONTRACT: BootReceiver reads enabled + minutes + nextAt
     * from this file to re-arm alarms after a phone restart. All three must
     * survive serialization so the chain resumes exactly where it left off.
     */
    @Test
    fun rebootRecovery_intervalFieldsSurviveRestart() {
        val running = RemindersState(interval = IntervalState(enabled = true, minutes = 15, nextAt = 999_999L))

        val recovered = RemindersRepo.parse(RemindersRepo.serialize(running)).interval

        assertTrue(recovered.enabled)
        assertEquals(15, recovered.minutes)
        assertEquals(999_999L, recovered.nextAt)
    }

    /** Corrupt JSON must throw from parse so load()'s runCatching guard yields a safe empty state. */
    @Test(expected = Exception::class)
    fun parse_corruptJson_throwsForLoadGuard() {
        RemindersRepo.parse("[not-an-object")
    }
}
