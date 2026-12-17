package com.astra.schedule.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.astra.schedule.MainActivity
import com.astra.schedule.R
import com.astra.schedule.data.Lesson
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.util.TimeUtils

/**
 * Уведомления о парах:
 *  - постоянное «статусное» — что идёт сейчас и что дальше;
 *  - напоминание за N минут до начала.
 *
 * Оба канала создаются лениво, разрешение на Android 13+ проверяется здесь,
 * поэтому отправка никогда не падает на устройстве без разрешения.
 */
object LessonNotifier {

    const val CHANNEL_STATUS = "lesson_status"
    const val CHANNEL_REMINDER = "lesson_reminder"

    private const val ID_STATUS = 1001
    private const val ID_REMINDER = 2000

    /** Можно ли показать уведомление (разрешение + системный тумблер). */
    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        if (nm.getNotificationChannel(CHANNEL_STATUS) == null) {
            val channel = NotificationChannel(
                CHANNEL_STATUS,
                context.getString(R.string.channel_status),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_status_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }

        if (nm.getNotificationChannel(CHANNEL_REMINDER) == null) {
            val channel = NotificationChannel(
                CHANNEL_REMINDER,
                context.getString(R.string.channel_reminder),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_reminder_desc)
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    // ------------------------------------------------------------ статус

    /** Постоянное уведомление «сейчас идёт» / «дальше» / «завтра». */
    fun update(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        if (!ScheduleRepository.statusNotification(context) || !canPost(context)) {
            runCatching { nm.cancel(ID_STATUS) }
            return
        }

        val today = TimeUtils.todayIsoDay()
        val now = TimeUtils.nowMinutes()
        val lessons = runCatching { ScheduleRepository.lessonsForDay(context, today) }
            .getOrDefault(emptyList())
        val current = lessons.firstOrNull { now >= it.startMin && now < it.endMin }
        val next = lessons.firstOrNull { it.startMin > now }

        if (current == null && next == null) {
            // На сегодня всё: показываем ближайшую пару завтра, если она есть.
            val tomorrow = TimeUtils.tomorrowIsoDay()
            val first = runCatching { ScheduleRepository.lessonsForDay(context, tomorrow) }
                .getOrDefault(emptyList())
                .firstOrNull()
            if (first == null) {
                runCatching { nm.cancel(ID_STATUS) }
                return
            }
            ensureChannels(context)
            post(
                context,
                title = context.getString(R.string.status_tomorrow, first.start, first.subject),
                text = meta(first),
                lessonId = first.id,
                progress = -1
            )
            return
        }

        ensureChannels(context)
        if (current != null) {
            val left = (current.endMin - now).coerceAtLeast(0)
            val total = current.durationMin.coerceAtLeast(1)
            val percent = ((total - left) * 100 / total).coerceIn(0, 100)
            post(
                context,
                title = context.getString(R.string.status_now, current.subject),
                text = context.getString(R.string.status_left, TimeUtils.duration(left)) +
                    " · " + meta(current).takeIf { it.isNotBlank() }.orEmpty(),
                lessonId = current.id,
                progress = percent
            )
        } else if (next != null) {
            val inMinutes = (next.startMin - now).coerceAtLeast(0)
            post(
                context,
                title = context.getString(R.string.status_next, next.start, next.subject),
                text = context.getString(R.string.status_in, TimeUtils.duration(inMinutes)) +
                    " · " + meta(next).takeIf { it.isNotBlank() }.orEmpty(),
                lessonId = next.id,
                progress = -1
            )
        }
    }

    private fun post(
        context: Context,
        title: String,
        text: String,
        lessonId: Long,
        progress: Int
    ) {
        val builder = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(text.trim().trimStart('·').trim())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.trim().trimStart('·').trim()))
            .setContentIntent(openApp(context, lessonId))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (progress >= 0) {
            builder.setProgress(100, progress, false)
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(ID_STATUS, builder.build())
        }
    }

    // ------------------------------------------------------------ напоминание

    fun notifyReminder(
        context: Context,
        subject: String,
        start: String,
        end: String,
        room: String,
        teacher: String,
        lead: Int
    ) {
        if (!canPost(context)) return
        ensureChannels(context)

        val where = listOfNotNull(
            room.takeIf { it.isNotBlank() }?.let { "ауд. $it" },
            teacher.takeIf { it.isNotBlank() }
        ).joinToString(" · ")

        val text = buildString {
            append(TimeUtils.range(start, end))
            if (where.isNotBlank()) append(" · ").append(where)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(context.getString(R.string.reminder_title, lead, subject))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context, 0L))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        runCatching {
            NotificationManagerCompat.from(context)
                .notify(ID_REMINDER + (subject.hashCode() and 0xFF), notification)
        }
    }

    // ------------------------------------------------------------ прочее

    private fun meta(lesson: Lesson): String = buildString {
        append(TimeUtils.range(lesson.start, lesson.end))
        if (lesson.room.isNotBlank()) append(" · ауд. ").append(lesson.room)
        if (lesson.teacher.isNotBlank()) append(" · ").append(lesson.teacher)
    }

    private fun openApp(context: Context, lessonId: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (lessonId > 0L) putExtra("lesson_id", lessonId)
        }
        return PendingIntent.getActivity(
            context,
            (300 + lessonId).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
