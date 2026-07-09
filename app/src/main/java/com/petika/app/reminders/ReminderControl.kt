package com.petika.app.reminders

import android.content.Context
import com.petika.app.data.CalendarRepo
import com.petika.app.data.RemindersRepo

/**
 * One code path for arming / cancelling every reminder (B-3c). Used by the boot
 * receiver, the notifications master switch, and the vault-change flow — so those
 * three can never drift apart.
 */
object ReminderControl {

    /** Re-arm every active suite, the calendar chain, and the interval from JSON. */
    suspend fun reArmAll(context: Context) {
        val state = RemindersRepo.load(context)
        state.suites
            .filter { it.id in state.activeSuiteIds }
            .forEach { ReminderScheduler.scheduleSuite(context, it) }

        CalendarRepo.load(context)
        ReminderScheduler.scheduleCalendar(context, CalendarRepo.notes.value)

        if (state.interval.enabled) {
            val next = ReminderScheduler.scheduleInterval(context, state.interval.minutes)
            RemindersRepo.update(context) {
                it.copy(interval = it.interval.copy(nextAt = next))
            }
        }
    }

    /** Cancel every armed alarm without touching the JSON state (so ON can restore it). */
    suspend fun cancelAll(context: Context) {
        val state = RemindersRepo.load(context)
        state.suites.forEach { ReminderScheduler.cancelSuite(context, it.id) }
        ReminderScheduler.cancelCalendar(context)
        ReminderScheduler.cancelInterval(context)
    }
}
