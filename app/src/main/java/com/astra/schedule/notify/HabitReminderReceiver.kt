package com.astra.schedule.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.astra.schedule.data.ScheduleRepository

/** Показывает напоминание «отметьте привычку». */
class HabitReminderReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_NAME = "habit_name"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!ScheduleRepository.habitReminders(context)) return
        val name = intent.getStringExtra(EXTRA_NAME)?.takeIf { it.isNotBlank() } ?: return
        HabitNotifier.notifyHabit(context, name)
    }
}
