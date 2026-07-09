package com.petika.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.petika.app.data.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        runBlocking {
            // Respect the master switch — don't re-arm anything if notifications are off.
            if (!SettingsStore(context).notificationsEnabled.first()) return@runBlocking
            ReminderControl.reArmAll(context)
        }
    }
}
