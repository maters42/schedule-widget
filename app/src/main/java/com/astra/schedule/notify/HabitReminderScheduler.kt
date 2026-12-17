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
 * Ставит ежедневные будильники для привычек с указанным временем.
 *
 * На неделю вперёд, как и напоминания о парах: так проще отменять устаревшие
 * будильники без риска оставить «вечный» повтор, который не убрать.
 * requestCode = habitId * 100 + смещение дня (0..6).
 */
object HabitReminderScheduler {

    private const val PREFS = "habit_reminder_prefs"
    private const val KEY_CODES = "codes"
    private const val KEY_LAST = "last_reschedule"

    private const val HORIZON_DAYS = 7
    private const val THROTTLE_MS = 10L * 60L * 1000L

    /**
     * Пересобирает будильники на неделю вперёд.
     *
     * [force] = false используется при плановом обновлении виджета: если
     * будильники ставили меньше 10 минут назад, повторно их не трогаем.
     */
    fun reschedule(context: Context, force: Boolean = true) {
        val stamp = System.currentTimeMillis()
        if (!force && stamp - lastReschedule(context) < THROTTLE_MS) return
        setLastReschedule(context, stamp)

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        cancelOld(context, alarmManager)

        if (!ScheduleRepository.habitReminders(context)) {
            saveCodes(context, IntArray(0))
            return
        }
        if (!HabitNotifier.canPost(context)) {
            // Разрешение могут выдать позже — тогда расписание пересоберётся
            // при следующем запуске приложения. Будильники без показа бесполезны.
            saveCodes(context, IntArray(0))
            return
        }

        val now = System.currentTimeMillis()
        val codes = mutableListOf<Int>()

        for (habit in ScheduleRepository.loadHabits(context)) {
            if (habit.time.isBlank()) continue
            val minutes = TimeUtils.toMinutes(habit.time)
            for (offset in 0 until HORIZON_DAYS) {
                val trigger = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, offset)
                    set(Calendar.HOUR_OF_DAY, minutes / 60)
                    set(Calendar.MINUTE, minutes % 60)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val at = trigger.timeInMillis
                if (at <= now + 5_000L) continue

                val requestCode = (habit.id * 100L + offset).toInt()
                val intent = Intent(context, HabitReminderReceiver::class.java).apply {
                    putExtra(HabitReminderReceiver.EXTRA_NAME, habit.name)
                }
                val pending = PendingIntent.getBroadcast(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        !alarmManager.canScheduleExactAlarms()
                    ) {
                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP, at, pending
                        )
                    } else {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP, at, pending
                        )
                    }
                    codes.add(requestCode)
                }
            }
        }

        saveCodes(context, codes.toIntArray())
    }

    private fun cancelOld(context: Context, alarmManager: AlarmManager) {
        loadCodes(context).forEach { code ->
            val intent = Intent(context, HabitReminderReceiver::class.java)
            val pending = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pending != null) {
                alarmManager.cancel(pending)
                pending.cancel()
            }
        }
        saveCodes(context, IntArray(0))
    }

    private fun saveCodes(context: Context, codes: IntArray) {
        val arr = JSONArray()
        codes.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_CODES, arr.toString()).apply()
    }

    private fun loadCodes(context: Context): List<Int> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CODES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optInt(it) }
        }.getOrDefault(emptyList())
    }

    private fun lastReschedule(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST, 0L)

    private fun setLastReschedule(context: Context, value: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_LAST, value).apply()
    }
}
