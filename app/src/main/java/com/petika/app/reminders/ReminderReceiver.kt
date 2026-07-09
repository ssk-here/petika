package com.petika.app.reminders

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.petika.app.MainActivity
import com.petika.app.PetikaApp
import com.petika.app.data.CalendarRepo
import com.petika.app.data.RemindersRepo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class ReminderReceiver : BroadcastReceiver() {

    // Reading reminders.json / calendar.json over SAF can be slow on a cold process;
    // goAsync() moves the work off the ~10s main-thread broadcast budget (P2-3).
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                handle(context, intent)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun handle(context: Context, intent: Intent) {
        // Belt and braces: even if an alarm slips through, never post when the
        // master notifications switch is off (B-3a).
        if (!runBlocking { com.petika.app.data.SettingsStore(context).notificationsEnabled.first() }) return
        when (intent.action) {
            ReminderScheduler.ACTION_SUITE -> {
                val suiteId = intent.getStringExtra(ReminderScheduler.EXTRA_SUITE_ID) ?: return
                val label = intent.getStringExtra(ReminderScheduler.EXTRA_LABEL) ?: "Reminder"
                val state = runBlocking { RemindersRepo.load(context) }
                val suite = state.suites.find { it.id == suiteId } ?: return
                if (suiteId !in state.activeSuiteIds) return
                notify(
                    context,
                    (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
                    suite.name,
                    label
                )
                ReminderScheduler.scheduleSuite(context, suite)
            }

            ReminderScheduler.ACTION_CALENDAR -> {
                val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "Calendar"
                val text = intent.getStringExtra(ReminderScheduler.EXTRA_TEXT) ?: ""
                notify(
                    context,
                    (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
                    title,
                    text
                )
                runBlocking { CalendarRepo.load(context) }
                ReminderScheduler.scheduleCalendar(context, CalendarRepo.notes.value)
            }

            ReminderScheduler.ACTION_INTERVAL -> {
                val state = runBlocking { RemindersRepo.load(context) }
                if (!state.interval.enabled) return
                notify(
                    context, 2, "Reminder",
                    "Your every-${state.interval.minutes}-minute reminder"
                )
                val next = ReminderScheduler.scheduleInterval(context, state.interval.minutes)
                runBlocking {
                    RemindersRepo.update(context) {
                        it.copy(interval = it.interval.copy(nextAt = next))
                    }
                }
            }
        }
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        val tapIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, PetikaApp.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(tapIntent)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            context.getSystemService(NotificationManager::class.java).notify(id, notification)
        } catch (_: SecurityException) {
            // Notification permission revoked; alarm chain keeps running silently.
        }
    }
}
