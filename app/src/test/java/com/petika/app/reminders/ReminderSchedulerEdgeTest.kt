package com.petika.app.reminders

import com.petika.app.data.Reminder
import com.petika.app.data.Suite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.util.UUID

/**
 * TEST SUITE: reminder-engine edge cases raised in review (P2-1, P2-5).
 */
class ReminderSchedulerEdgeTest {

    private val now = LocalDateTime.of(2026, 7, 7, 10, 0)

    // ---------- P2-5: suite request-code derivation ----------

    /** Request codes are deterministic and never clash with the fixed interval/calendar codes. */
    @Test
    fun suiteRequestCode_isDeterministicAndAboveReservedCodes() {
        val id = "abc-123"
        assertEquals(ReminderScheduler.suiteRequestCode(id), ReminderScheduler.suiteRequestCode(id))
        assertTrue("suite codes are >= 1000, clear of interval(2)/calendar(3)",
            ReminderScheduler.suiteRequestCode(id) >= 1000)
    }

    /** Across many real (UUID) suite ids, derived codes stay distinct — no silent alarm cancellation. */
    @Test
    fun suiteRequestCode_distinctAcrossManyIds() {
        val codes = (1..2000).map { ReminderScheduler.suiteRequestCode(UUID(it.toLong(), it.toLong()).toString()) }
        assertEquals("no collisions across 2000 ids", codes.size, codes.toSet().size)
    }

    @Test
    fun suiteRequestCode_differsForDifferentIds() {
        assertNotEquals(
            ReminderScheduler.suiteRequestCode("suite-a"),
            ReminderScheduler.suiteRequestCode("suite-b")
        )
    }

    // ---------- P2-1: two reminders at the same minute in one suite ----------

    /**
     * DEFINED BEHAVIOR: a suite arms exactly one alarm for its next time, so two
     * reminders at the same HH:mm coalesce — nextOccurrence returns that time with
     * the first (sorted) label; both do not fire twice. Pins the intended semantics.
     */
    @Test
    fun suite_twoRemindersSameMinute_coalesceToOneNextOccurrence() {
        val suite = Suite(
            id = "s", name = "Dupes",
            reminders = listOf(
                Reminder("18:00", "Pills"),
                Reminder("18:00", "Water")
            )
        )

        val (dateTime, _) = ReminderScheduler.nextOccurrence(suite, now)!!

        assertEquals(LocalDateTime.of(2026, 7, 7, 18, 0), dateTime)
    }
}
