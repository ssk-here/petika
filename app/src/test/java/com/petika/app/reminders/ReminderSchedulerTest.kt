package com.petika.app.reminders

import com.petika.app.data.DayEntry
import com.petika.app.data.Reminder
import com.petika.app.data.Suite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

/**
 * TEST SUITE: Reminder scheduling logic — "what fires next, and when?"
 *
 * Two pure functions drive every alarm in the app (each fired alarm
 * schedules the next one, so a wrong answer here means silent, permanently
 * dead reminders):
 *
 *  - [ReminderScheduler.nextOccurrence]: for an active suite repeating its
 *    times daily, find the next time strictly after "now".
 *  - [ReminderScheduler.nextCalendarReminder]: for year-agnostic calendar
 *    notes with an optional "HH:mm" reminder, scan up to 366 days ahead and
 *    find the soonest one (handles year rollover for birthdays).
 *
 * "now" is injected so every test is deterministic. Includes date edge
 * cases: day rollover, YEAR rollover (Dec 31 → Jan 1), and leap-day
 * reminders inside and outside the 366-day scan window.
 */
class ReminderSchedulerTest {

    // Tuesday 7 July 2026, 10:00 in the morning.
    private val now: LocalDateTime = LocalDateTime.of(2026, 7, 7, 10, 0)

    // ---------- suites ----------

    /** With times before and after "now", the next time later TODAY must be picked, with its label. */
    @Test
    fun suite_picksNextTimeLaterToday() {
        val suite = Suite(
            id = "s", name = "Routine",
            reminders = listOf(
                Reminder("08:00", "Too early"),
                Reminder("12:30", "Lunch walk"),
                Reminder("21:00", "Wind down")
            )
        )

        val (fireAt, label) = ReminderScheduler.nextOccurrence(suite, now)!!

        assertEquals(LocalDateTime.of(2026, 7, 7, 12, 30), fireAt)
        assertEquals("Lunch walk", label)
    }

    /** After the day's last time has passed, the suite must roll over to its EARLIEST time tomorrow. */
    @Test
    fun suite_rollsOverToEarliestTimeTomorrow() {
        val suite = Suite(
            id = "s", name = "Routine",
            reminders = listOf(Reminder("06:00", "First"), Reminder("09:00", "Second"))
        )
        val evening = LocalDateTime.of(2026, 7, 7, 22, 0)

        val (fireAt, label) = ReminderScheduler.nextOccurrence(suite, evening)!!

        assertEquals(LocalDateTime.of(2026, 7, 8, 6, 0), fireAt)
        assertEquals("First", label)
    }

    /** YEAR ROLLOVER: at 23:45 on 31 Dec the next fire must land on 1 Jan of the NEW year. */
    @Test
    fun suite_rollsOverAcrossYearBoundary() {
        val suite = Suite(id = "s", name = "N", reminders = listOf(Reminder("06:00", "Morning")))
        val newYearsEve = LocalDateTime.of(2026, 12, 31, 23, 45)

        val (fireAt, _) = ReminderScheduler.nextOccurrence(suite, newYearsEve)!!

        assertEquals(LocalDateTime.of(2027, 1, 1, 6, 0), fireAt)
    }

    /** A reminder at exactly "now" is NOT after now — it must not refire immediately (notification loop guard). */
    @Test
    fun suite_timeExactlyNow_isSkippedToAvoidRefireLoop() {
        val suite = Suite(id = "s", name = "N", reminders = listOf(Reminder("10:00", "Now")))

        val (fireAt, _) = ReminderScheduler.nextOccurrence(suite, now)!!

        assertEquals(LocalDateTime.of(2026, 7, 8, 10, 0), fireAt)
    }

    /** A suite with no reminders must yield null (nothing to arm). */
    @Test
    fun suite_empty_returnsNull() {
        assertNull(ReminderScheduler.nextOccurrence(Suite(id = "s", name = "Empty"), now))
    }

    /** Corrupt time strings (hand-edited JSON) must be ignored, not crash the alarm chain. */
    @Test
    fun suite_invalidTimeStrings_areIgnored() {
        val suite = Suite(
            id = "s", name = "Mixed",
            reminders = listOf(Reminder("25:99", "Broken"), Reminder("11:00", "Valid"))
        )

        val (fireAt, label) = ReminderScheduler.nextOccurrence(suite, now)!!

        assertEquals(LocalDateTime.of(2026, 7, 7, 11, 0), fireAt)
        assertEquals("Valid", label)
    }

    // ---------- calendar note reminders ----------

    /** A reminder later today must be chosen over one on a later date. */
    @Test
    fun calendar_picksTodayReminderBeforeLaterDates() {
        val notes = mapOf(
            "07-07" to listOf(DayEntry("Dentist", "3pm appointment", reminder = "15:00")),
            "07-08" to listOf(DayEntry("Other", "", reminder = "08:00"))
        )

        val (fireAt, title, summary) = ReminderScheduler.nextCalendarReminder(notes, now)!!

        assertEquals(LocalDateTime.of(2026, 7, 7, 15, 0), fireAt)
        assertEquals("Dentist", title)
        assertEquals("3pm appointment", summary)
    }

    /** A birthday whose time already passed today must fire NEXT YEAR on the same MM-dd (year-agnostic rollover). */
    @Test
    fun calendar_pastTimeToday_rollsOverToNextYear() {
        val notes = mapOf("07-07" to listOf(DayEntry("Bday", "", reminder = "08:00")))

        val (fireAt, _, _) = ReminderScheduler.nextCalendarReminder(notes, now)!!

        assertEquals(LocalDateTime.of(2027, 7, 7, 8, 0), fireAt)
    }

    /** LEAP DAY within scan range: from mid-2027, a 29-Feb reminder must fire on 29 Feb 2028. */
    @Test
    fun calendar_leapDayReminder_firesOnRealLeapDay() {
        val notes = mapOf("02-29" to listOf(DayEntry("Leap bday", "", reminder = "09:00")))
        val midway = LocalDateTime.of(2027, 6, 1, 12, 0) // 2028-02-29 is ~273 days away

        val (fireAt, _, _) = ReminderScheduler.nextCalendarReminder(notes, midway)!!

        assertEquals(LocalDateTime.of(2028, 2, 29, 9, 0), fireAt)
    }

    /**
     * LEAP DAY beyond scan range (documented limitation): from mid-2026 the
     * next real 29 Feb (2028) is > 366 days away, so nothing is armed yet.
     * The daily re-scan arms it once it comes within range.
     */
    @Test
    fun calendar_leapDayBeyondScanWindow_returnsNullForNow() {
        val notes = mapOf("02-29" to listOf(DayEntry("Leap bday", "", reminder = "09:00")))

        assertNull(ReminderScheduler.nextCalendarReminder(notes, now)) // now = July 2026
    }

    /** Notes without reminder times must never produce an alarm. */
    @Test
    fun calendar_notesWithoutReminders_returnNull() {
        val notes = mapOf("07-12" to listOf(DayEntry("Just a note", "no alarm")))

        assertNull(ReminderScheduler.nextCalendarReminder(notes, now))
    }

    /** Several reminders on the same day: the earliest still-upcoming one wins. */
    @Test
    fun calendar_multipleRemindersSameDay_earliestUpcomingWins() {
        val notes = mapOf(
            "07-07" to listOf(
                DayEntry("Late", "", reminder = "20:00"),
                DayEntry("Soon", "", reminder = "11:30"),
                DayEntry("Past", "", reminder = "07:00")
            )
        )

        val (fireAt, title, _) = ReminderScheduler.nextCalendarReminder(notes, now)!!

        assertEquals(LocalDateTime.of(2026, 7, 7, 11, 30), fireAt)
        assertEquals("Soon", title)
    }

    /** An empty calendar must yield null. */
    @Test
    fun calendar_empty_returnsNull() {
        assertNull(ReminderScheduler.nextCalendarReminder(emptyMap(), now))
    }
}
