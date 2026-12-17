package com.astra.schedule.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.astra.schedule.notify.HabitReminderScheduler

/** После перезагрузки/обновления приложения/смены времени возвращаем виджет и будильники в строй. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                runCatching { WidgetUpdater.refreshAll(context) }
                runCatching { HabitReminderScheduler.reschedule(context) }
            }
        }
    }
}
