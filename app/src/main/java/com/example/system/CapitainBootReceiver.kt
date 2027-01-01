package com.example.system

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.CapitainDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores pending AlarmManager reminders from Room after device reboot,
 * clock/timezone changes, or exact-alarm permission changes.
 */
class CapitainBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val now = System.currentTimeMillis()
                val tasks = CapitainDatabase.getInstance(context).taskDao().getAll()
                tasks.forEach { task ->
                    if (!task.done && task.dueAtMillis > now + 1_000L && task.reminderCode != 0) {
                        ReminderScheduler.schedule(
                            context = context,
                            title = task.title,
                            triggerAtMillis = task.dueAtMillis,
                            requestCode = task.reminderCode
                        )
                    }
                }
                CapitainWidgetProvider.refreshAll(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
}
