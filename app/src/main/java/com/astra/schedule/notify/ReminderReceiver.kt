package com.astra.schedule.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.astra.schedule.data.ScheduleRepository

/** Показывает напоминание о паре за N минут до начала. */
class ReminderReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_SUBJECT = "subject"
        const val EXTRA_START = "start"
        const val EXTRA_END = "end"
        const val EXTRA_ROOM = "room"
        const val EXTRA_TEACHER = "teacher"
        const val EXTRA_LEAD = "lead"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!ScheduleRepository.remindersEnabled(context)) return
        val subject = intent.getStringExtra(EXTRA_SUBJECT)?.takeIf { it.isNotBlank() } ?: return
        LessonNotifier.notifyReminder(
            context = context,
            subject = subject,
            start = intent.getStringExtra(EXTRA_START).orEmpty(),
            end = intent.getStringExtra(EXTRA_END).orEmpty(),
            room = intent.getStringExtra(EXTRA_ROOM).orEmpty(),
            teacher = intent.getStringExtra(EXTRA_TEACHER).orEmpty(),
            lead = intent.getIntExtra(EXTRA_LEAD, 10)
        )
    }
}
