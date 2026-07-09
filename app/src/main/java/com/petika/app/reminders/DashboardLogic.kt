package com.petika.app.reminders

import com.petika.app.data.DayEntry
import com.petika.app.data.RemindersState
import java.time.ZoneId

/**
 * Pure logic behind the Home dashboard's stat cards — extracted from the UI so
 * it can be unit-tested deterministically.
 */
object DashboardLogic {

    /**
     * Earliest upcoming reminder across all three reminder sources:
     * active suites, the every-X-minutes interval timer (whose next fire time
     * is persisted in reminders.json), and calendar-note reminders.
     * Returns (fireAtEpochMillis, label) or null when nothing is armed.
     */
    fun nextReminder(
        state: RemindersState,
        notes: Map<String, List<DayEntry>>,
        now: Long
    ): Pair<Long, String>? {
        val zone = ZoneId.systemDefault()
        val candidates = mutableListOf<Pair<Long, String>>()
        state.suites
            .filter { it.id in state.activeSuiteIds }
            .forEach { suite ->
                ReminderScheduler.nextOccurrence(suite)?.let { (dt, label) ->
                    candidates += dt.atZone(zone).toInstant().toEpochMilli() to label
                }
            }
        if (state.interval.enabled && state.interval.nextAt > now) {
            candidates += state.interval.nextAt to "Every ${state.interval.minutes} min"
        }
        ReminderScheduler.nextCalendarReminder(notes)?.let { (dt, title, _) ->
            candidates += dt.atZone(zone).toInstant().toEpochMilli() to title
        }
        return candidates.filter { it.first > now }.minByOrNull { it.first }
    }

    /** "in 2d 3h" / "in 3h 15m" / "in 42m" — the countdown shown on the Home card. */
    fun formatCountdown(millis: Long): String {
        val totalMin = millis / 60_000
        val days = totalMin / (60 * 24)
        val hours = (totalMin % (60 * 24)) / 60
        val mins = totalMin % 60
        return when {
            days > 0 -> "in ${days}d ${hours}h"
            hours > 0 -> "in ${hours}h ${mins}m"
            else -> "in ${mins}m"
        }
    }
}
