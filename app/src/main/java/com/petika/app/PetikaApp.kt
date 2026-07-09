package com.petika.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.petika.app.data.CrashLog

class PetikaApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // No network → no crash reporting. Persist the last crash locally so it can
        // be read/shared from About (P3-2), then defer to the platform handler.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            CrashLog.record(this, thread, throwable)
            previous?.uncaughtException(thread, throwable)
        }

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Petika reminder notifications"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "reminders"
    }
}
