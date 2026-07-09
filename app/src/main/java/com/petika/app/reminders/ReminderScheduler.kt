package com.petika.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.petika.app.data.DayEntry
import com.petika.app.data.Suite
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Repeating exact alarms are implemented by chaining: each fired alarm
 * schedules the next one. This survives Doze via setExactAndAllowWhileIdle.
 * Each active suite keeps exactly one alarm armed — for its next upcoming time.
 */
object ReminderScheduler {

    const val ACTION_SUITE = "com.petika.app.SUITE_REMINDER"
    const val ACTION_INTERVAL = "com.petika.app.INTERVAL_REMINDER"
    const val ACTION_CALENDAR = "com.petika.app.CALENDAR_REMINDER"
    const val EXTRA_SUITE_ID = "suiteId"
    const val EXTRA_LABEL = "label"
    const val EXTRA_TITLE = "title"
    const val EXTRA_TEXT = "text"

    private const val CODE_INTERVAL = 2
    private const val CODE_CALENDAR = 3

    private val DAY_KEY = DateTimeFormatter.ofPattern("MM-dd")

    // ---------- suites ----------

    /**
     * Next fire (date-time + label) for a suite that repeats daily.
     * [now] is injectable for deterministic tests.
     */
    fun nextOccurrence(
        suite: Suite,
        now: LocalDateTime = LocalDateTime.now()
    ): Pair<LocalDateTime, String>? {
        val parsed = suite.reminders.mapNotNull { r ->
            runCatching { LocalTime.parse(r.time) }.getOrNull()?.let { it to r.label }
        }.sortedBy { it.first }
        if (parsed.isEmpty()) return null
        val today = now.toLocalDate()
        val todayNext = parsed.firstOrNull { it.first.atDate(today).isAfter(now) }
        return if (todayNext != null) {
            todayNext.first.atDate(today) to todayNext.second
        } else {
            parsed.first().first.atDate(today.plusDays(1)) to parsed.first().second
        }
    }

    fun scheduleSuite(context: Context, suite: Suite) {
        val (dateTime, label) = nextOccurrence(suite) ?: return
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_SUITE)
            .putExtra(EXTRA_SUITE_ID, suite.id)
            .putExtra(EXTRA_LABEL, label)
        val pi = PendingIntent.getBroadcast(
            context, suiteRequestCode(suite.id), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val millis = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        setAlarm(context, millis, pi)
    }

    fun cancelSuite(context: Context, suiteId: String) {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_SUITE)
        val pi = PendingIntent.getBroadcast(
            context, suiteRequestCode(suiteId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        context.getSystemService(AlarmManager::class.java).cancel(pi)
    }

    // A suite's alarm PendingIntent request code. Derived from the suite id over a
    // ~268M-value space; distinct across any realistic number of suites (P2-5). The
    // ids are random UUIDs, so a collision would need a 32-bit hashCode clash between
    // two live suites — astronomically unlikely. `internal` for the collision test.
    internal fun suiteRequestCode(id: String) = 1000 + (id.hashCode() and 0x0FFFFFFF)

    // ---------- calendar note reminders ----------

    /**
     * Next calendar-note reminder within the coming year: (date-time, title, summary).
     * [now] is injectable for deterministic tests.
     */
    fun nextCalendarReminder(
        notes: Map<String, List<DayEntry>>,
        now: LocalDateTime = LocalDateTime.now()
    ): Triple<LocalDateTime, String, String>? {
        val today = now.toLocalDate()
        for (offset in 0..366L) {
            val date = today.plusDays(offset)
            val entries = notes[date.format(DAY_KEY)] ?: continue
            val candidate = entries.mapNotNull { e ->
                e.reminder
                    ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
                    ?.let { t -> date.atTime(t) to e }
            }
                .filter { it.first.isAfter(now) }
                .minByOrNull { it.first }
            if (candidate != null) {
                return Triple(candidate.first, candidate.second.title, candidate.second.summary)
            }
        }
        return null
    }

    /** (Re)arm the single chained alarm for calendar-note reminders. */
    fun scheduleCalendar(context: Context, notes: Map<String, List<DayEntry>>) {
        val next = nextCalendarReminder(notes)
        if (next == null) {
            cancelCalendar(context)
            return
        }
        val (dateTime, title, text) = next
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_CALENDAR)
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_TEXT, text)
        val pi = PendingIntent.getBroadcast(
            context, CODE_CALENDAR, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAlarm(context, dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
    }

    fun cancelCalendar(context: Context) {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_CALENDAR)
        val pi = PendingIntent.getBroadcast(
            context, CODE_CALENDAR, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        context.getSystemService(AlarmManager::class.java).cancel(pi)
    }

    // ---------- every X minutes ----------

    /** Arms the alarm and returns the trigger time so callers can persist it. */
    fun scheduleInterval(context: Context, minutes: Int): Long {
        val millis = System.currentTimeMillis() + minutes * 60_000L
        setAlarm(context, millis, intervalPending(context))
        return millis
    }

    fun cancelInterval(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(intervalPending(context))
    }

    private fun intervalPending(context: Context): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_INTERVAL)
        return PendingIntent.getBroadcast(
            context, CODE_INTERVAL, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ---------- shared ----------

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    private fun setAlarm(context: Context, triggerAtMillis: Long, pi: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java)
        if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } else {
            // Without the exact-alarm permission the system may delay this a bit.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }
}
