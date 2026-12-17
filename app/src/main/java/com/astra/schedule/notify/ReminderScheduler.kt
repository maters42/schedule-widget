package com.astra.schedule.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.util.TimeUtils
import org.json.JSONArray
import java.util.Calendar

/**
 * Планирует напоминания «за N минут до пары» на неделю вперёд.
 *
 * Точные будильники ставим, если система разрешает; иначе — обычный
 * setAndAllowWhileIdle (может сработать на несколько минут позже).
 * Список выданных request code'ов храним, чтобы отменять устаревшие
 * напоминания при изменении расписания.
 */
object ReminderScheduler {

    private const val PREFS = "reminder_prefs"
    private const val KEY_CODES = "codes"
    private const val KEY_LAST = "last_reschedule"

    private const val DAY_MS = 86_400_000L
    private const val HORIZON_DAYS = 7
    private const val THROTTLE_MS = 10L * 60L * 1000L

    fun reschedule(context: Context, force: Boolean = false) {
        try {
            val now = System.currentTimeMillis()
            if (!force && now - lastReschedule(context) < THROTTLE_MS) return
            setLastReschedule(context, now)

            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            cancelAll(context, am)

            if (!ScheduleRepository.remindersEnabled(context)) return

            val lead = ScheduleRepository.reminderLead(context)
            val codes = JSONArray()
            var scheduled = 0

            for (offset in 0..HORIZON_DAYS) {
                val dayStart = startOfDay(now + offset * DAY_MS)
                val lessons = runCatching {
                    ScheduleRepository.lessonsForDate(context, dayStart + 12L * 3_600_000L)
                }.getOrDefault(emptyList())

                for (lesson in lessons) {
                    val at = dayStart + lesson.startMin * 60_000L - lead * 60_000L
                    if (at <= now + 20_000L) continue
                    if (at > now + (HORIZON_DAYS + 1) * DAY_MS) continue

                    val code = requestCode(lesson.id, offset)
                    val intent = Intent(context, ReminderReceiver::class.java).apply {
                        putExtra(ReminderReceiver.EXTRA_SUBJECT, lesson.subject)
                        putExtra(ReminderReceiver.EXTRA_START, lesson.start)
                        putExtra(ReminderReceiver.EXTRA_END, lesson.end)
                        putExtra(ReminderReceiver.EXTRA_ROOM, lesson.room)
                        putExtra(ReminderReceiver.EXTRA_TEACHER, lesson.teacher)
                        putExtra(ReminderReceiver.EXTRA_LEAD, lead)
                    }
                    val pi = PendingIntent.getBroadcast(
                        context, code, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    setAlarm(am, at, pi)
                    codes.put(code)
                    scheduled++
                }
            }

            if (scheduled == 0) return
            prefs(context).edit().putString(KEY_CODES, codes.toString()).apply()
        } catch (_: Throwable) {
            // Напоминания не должны ломать приложение.
        }
    }

    // ------------------------------------------------------------ отмена

    private fun cancelAll(context: Context, am: AlarmManager) {
        val raw = prefs(context).getString(KEY_CODES, null) ?: return
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val code = arr.optInt(i, -1)
                if (code < 0) continue
                val pi = PendingIntent.getBroadcast(
                    context, code,
                    Intent(context, ReminderReceiver::class.java),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (pi != null) {
                    am.cancel(pi)
                    pi.cancel()
                }
            }
        }
        prefs(context).edit().remove(KEY_CODES).apply()
    }

    // ------------------------------------------------------------ будильники

    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** Уникальный код: id пары + смещение дня (переживает перезапуск). */
    private fun requestCode(lessonId: Long, dayOffset: Int): Int =
        ((lessonId and 0xFFFF) * 16 + dayOffset).toInt() + 9000

    private fun startOfDay(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun lastReschedule(context: Context): Long =
        prefs(context).getLong(KEY_LAST, 0L)

    private fun setLastReschedule(context: Context, value: Long) {
        prefs(context).edit().putLong(KEY_LAST, value).apply()
    }

    /** Удобно для настроек: описание ближайшего напоминания. */
    fun describe(context: Context): String {
        if (!ScheduleRepository.remindersEnabled(context)) return ""
        val lead = ScheduleRepository.reminderLead(context)
        return "за $lead ${TimeUtils.duration(lead)} до начала"
    }
}
