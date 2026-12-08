package com.astra.schedule.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.util.TimeUtils
import java.util.Calendar

/**
 * Будит виджет точно к началу/концу пар, чтобы «осталось N мин» было актуальным,
 * а также в полночь — чтобы сменился день.
 */
object WidgetScheduler {

    private const val REQUEST_CODE = 42

    fun schedule(context: Context) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val at = nextTransitionMillis(context)
            val intent = Intent(context, AlarmReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            try {
                if (am.canScheduleExactAlarmsCompat()) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                }
            } catch (e: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (t: Throwable) {
            // Виджет не должен падать из-за будильника.
        }
    }

    private fun AlarmManager.canScheduleExactAlarmsCompat(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            canScheduleExactAlarms()
        } else true
    }

    /** Ближайший момент, когда содержимое виджета меняется. */
    private fun nextTransitionMillis(context: Context): Long {
        val now = System.currentTimeMillis()
        val today = TimeUtils.todayIsoDay()
        val todayLessons = ScheduleRepository.lessonsForDay(context, today)

        val candidates = mutableListOf<Long>()

        for (lesson in todayLessons) {
            candidates += todayAt(lesson.startMin)
            candidates += todayAt(lesson.endMin)
        }
        // Полночь следующего дня
        candidates += tomorrowMidnight()

        return candidates.filter { it > now + 1_000 }.minOrNull()
            ?: (now + 30L * 60L * 1000L)
    }

    private fun todayAt(minutes: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, minutes / 60)
        c.set(Calendar.MINUTE, minutes % 60)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun tomorrowMidnight(): Long {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, 1)
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 5)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}
