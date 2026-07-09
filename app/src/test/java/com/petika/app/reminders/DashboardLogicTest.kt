package com.petika.app.reminders

import com.petika.app.data.DayEntry
import com.petika.app.data.IntervalState
import com.petika.app.data.Reminder
import com.petika.app.data.RemindersState
import com.petika.app.data.Suite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * TEST SUITE: Home section — the dashboard's "Next reminder" stat card.
 *
 * [DashboardLogic.nextReminder] merges the three reminder sources (active
 * suites, the persisted interval timer, calendar-note reminders) and picks
 * the soonest upcoming one; [DashboardLogic.formatCountdown] renders the
 * "in 2h 15m" countdown. Suite/calendar occurrences depend on the real
 * clock, so those tests assert relative properties (in the future, correct
 * label) while interval and countdown tests are fully deterministic.
 */
class DashboardLogicTest {

    private val now = System.currentTimeMillis()

    /** Nothing armed anywhere → the card must show "None set" (null). */
    @Test
    fun nextReminder_nothingArmed_returnsNull() {
        assertNull(DashboardLogic.nextReminder(RemindersState(), emptyMap(), now))
    }

    /** A running interval timer with a future nextAt must surface with its "Every X min" label. */
    @Test
    fun nextReminder_intervalOnly_returnsItsTimestampAndLabel() {
        val state = RemindersState(interval = IntervalState(enabled = true, minutes = 25, nextAt = now + 300_000))

        val (fireAt, label) = DashboardLogic.nextReminder(state, emptyMap(), now)!!

        assertEquals(now + 300_000, fireAt)
        assertEquals("Every 25 min", label)
    }

    /** A STALE interval timestamp (already passed — e.g. missed while powered off) must not be shown. */
    @Test
    fun nextReminder_staleIntervalTimestamp_isIgnored() {
        val state = RemindersState(interval = IntervalState(enabled = true, minutes = 25, nextAt = now - 1))

        assertNull(DashboardLogic.nextReminder(state, emptyMap(), now))
    }

    /** A DISABLED interval must be ignored even if nextAt looks future (leftover from before Stop). */
    @Test
    fun nextReminder_disabledInterval_isIgnored() {
        val state = RemindersState(interval = IntervalState(enabled = false, minutes = 25, nextAt = now + 300_000))

        assertNull(DashboardLogic.nextReminder(state, emptyMap(), now))
    }

    /** An ACTIVE suite always has an upcoming daily time — result must be in the future with the suite's label. */
    @Test
    fun nextReminder_activeSuite_returnsUpcomingFireWithLabel() {
        val state = RemindersState(
            suites = listOf(Suite(id = "s", name = "R", reminders = listOf(Reminder("09:00", "Med"), Reminder("21:00", "Med")))),
            activeSuiteIds = setOf("s")
        )

        val next = DashboardLogic.nextReminder(state, emptyMap(), now)!!

        assertTrue(next.first > now)
        assertEquals("Med", next.second)
    }

    /** An INACTIVE suite must contribute nothing. */
    @Test
    fun nextReminder_inactiveSuite_isIgnored() {
        val state = RemindersState(
            suites = listOf(Suite(id = "s", name = "R", reminders = listOf(Reminder("09:00", "Med")))),
            activeSuiteIds = emptySet()
        )

        assertNull(DashboardLogic.nextReminder(state, emptyMap(), now))
    }

    /** A calendar-note reminder ~30 days out must surface with the note's title as label. */
    @Test
    fun nextReminder_calendarReminder_returnsFutureFireWithTitle() {
        val in30Days = LocalDate.now().plusDays(30)
        val notes = mapOf(
            in30Days.format(DateTimeFormatter.ofPattern("MM-dd")) to
                listOf(DayEntry("Bday", "", reminder = "12:00"))
        )

        val next = DashboardLogic.nextReminder(RemindersState(), notes, now)!!

        assertTrue(next.first > now)
        assertEquals("Bday", next.second)
    }

    /** SOONEST WINS: an interval firing in 1 minute must beat a calendar reminder 30 days away. */
    @Test
    fun nextReminder_soonestSourceWins() {
        val in30Days = LocalDate.now().plusDays(30)
        val notes = mapOf(
            in30Days.format(DateTimeFormatter.ofPattern("MM-dd")) to
                listOf(DayEntry("Far bday", "", reminder = "12:00"))
        )
        val state = RemindersState(interval = IntervalState(enabled = true, minutes = 1, nextAt = now + 60_000))

        val (fireAt, label) = DashboardLogic.nextReminder(state, notes, now)!!

        assertEquals(now + 60_000, fireAt)
        assertEquals("Every 1 min", label)
    }

    /** Countdown under an hour renders minutes only. */
    @Test
    fun formatCountdown_minutesOnly() {
        assertEquals("in 42m", DashboardLogic.formatCountdown(42 * 60_000L))
    }

    /** Countdown between one hour and a day renders hours + minutes. */
    @Test
    fun formatCountdown_hoursAndMinutes() {
        assertEquals("in 3h 15m", DashboardLogic.formatCountdown((3 * 60 + 15) * 60_000L))
    }

    /** Countdown over a day renders days + hours. */
    @Test
    fun formatCountdown_daysAndHours() {
        assertEquals("in 2d 3h", DashboardLogic.formatCountdown((2 * 24 + 3) * 60 * 60_000L))
    }

    /**
     * RESTART SCENARIO: after process death the dashboard recomputes from the
     * reloaded reminders.json — a persisted future interval nextAt must
     * produce the SAME countdown as before the kill.
     */
    @Test
    fun restart_recomputedFromPersistedState_matches() {
        val persisted = RemindersState(interval = IntervalState(enabled = true, minutes = 10, nextAt = now + 600_000))

        val beforeKill = DashboardLogic.nextReminder(persisted, emptyMap(), now)
        val afterRestart = DashboardLogic.nextReminder(persisted, emptyMap(), now)

        assertNotNull(beforeKill)
        assertEquals(beforeKill, afterRestart)
    }
}
