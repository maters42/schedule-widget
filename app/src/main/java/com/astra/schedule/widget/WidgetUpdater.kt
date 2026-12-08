package com.astra.schedule.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.astra.schedule.MainActivity
import com.astra.schedule.R
import com.astra.schedule.data.Lesson
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.util.TimeUtils
import java.io.File
import java.util.Date

/**
 * Построение содержимого виджета и обновление всех экземпляров.
 *
 * Любая ошибка при построении/применении RemoteViews перехватывается: стектрейс
 * пишется в filesDir/last_crash.txt (меню → «Последняя ошибка»), а вместо
 * системной заглушки «Ошибка загрузки виджета» показывается резервный layout.
 */
object WidgetUpdater {

    const val ACTION_REFRESH = "com.astra.schedule.ACTION_REFRESH"

    fun refreshAll(context: Context) {
        try {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) update(context, mgr, id)
            runCatching { WidgetScheduler.schedule(context) }
        } catch (t: Throwable) {
            logCrash(context, t)
        }
    }

    fun update(context: Context, mgr: AppWidgetManager, widgetId: Int) {
        val views = try {
            build(context, mgr, widgetId)
        } catch (t: Throwable) {
            logCrash(context, t)
            fallback(context)
        }
        try {
            mgr.updateAppWidget(widgetId, views)
        } catch (t: Throwable) {
            logCrash(context, t)
        }
    }

    /** Минимальный безопасный виджет на случай, если основной не собрался. */
    private fun fallback(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_fallback)
        views.setOnClickPendingIntent(R.id.widget_fallback_root, openApp(context))
        return views
    }

    private fun logCrash(context: Context, t: Throwable) {
        runCatching {
            File(context.filesDir, "last_crash.txt").writeText(
                "time=${Date()}\n" +
                    "device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} " +
                    "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n" +
                    "where=widget\n\n" +
                    Log.getStackTraceString(t)
            )
        }
    }

    private fun openApp(context: Context): PendingIntent {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun build(context: Context, mgr: AppWidgetManager, widgetId: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_schedule)
        val today = TimeUtils.todayIsoDay()
        val now = TimeUtils.nowMinutes()

        val todayLessons = ScheduleRepository.lessonsForDay(context, today)
        val current = todayLessons.firstOrNull { now >= it.startMin && now < it.endMin }
        val upcoming = todayLessons.filter { it.endMin > now }

        // Заголовок
        val week = ScheduleRepository.activeWeek(context)
        views.setTextViewText(
            R.id.widget_title,
            "Сегодня · ${TimeUtils.dayName(today, short = true)} · $week нед"
        )

        val subtitle: String
        val badge: String
        when {
            current != null -> {
                subtitle = "сейчас идёт до ${current.end}"
                badge = "осталось ${TimeUtils.duration(current.endMin - now)}"
            }
            upcoming.isNotEmpty() -> {
                val next = upcoming.first()
                subtitle = "${upcoming.size} ${plural(upcoming.size)} · следующая в ${next.start}"
                badge = "через ${TimeUtils.duration(next.startMin - now)}"
            }
            else -> {
                subtitle = "на сегодня пар больше нет"
                badge = ""
            }
        }
        views.setTextViewText(R.id.widget_subtitle, subtitle)
        views.setTextViewText(R.id.widget_badge, badge)

        // Высота -> сколько строк поместится
        val options = mgr.getAppWidgetOptions(widgetId)
        val heightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            .let { if (it <= 0) 160 else it }
        val maxRows = ((heightDp - 52) / 50).coerceIn(1, 8)

        val rows = upcoming.take(maxRows)

        views.removeAllViews(R.id.widget_rows)
        for (row in rows) {
            val rv = RemoteViews(context.packageName, R.layout.widget_row)
            val isCurrent = current != null && row.id == current.id
            val isPast = row.endMin <= now

            rv.setTextViewText(R.id.row_main, row.subject.ifBlank { "Пара" })
            val info = buildString {
                append(TimeUtils.range(row.start, row.end))
                append(" · ")
                append(TimeUtils.duration(row.durationMin))
            }
            rv.setTextViewText(R.id.row_info, info)

            val roomText = buildString {
                if (row.room.isNotBlank()) append("ауд. ${row.room}")
                if (row.teacher.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(row.teacher)
                }
                if (row.type.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(row.type)
                }
            }
            if (roomText.isBlank()) {
                rv.setViewVisibility(R.id.row_room, View.GONE)
            } else {
                rv.setViewVisibility(R.id.row_room, View.VISIBLE)
                rv.setTextViewText(R.id.row_room, roomText)
            }

            val mainColor = when {
                isCurrent -> context.getColor(R.color.widget_text)
                isPast -> context.getColor(R.color.widget_text_past)
                else -> context.getColor(R.color.widget_text)
            }
            rv.setTextColor(R.id.row_main, mainColor)
            rv.setTextColor(
                R.id.row_info,
                if (isPast) context.getColor(R.color.widget_text_past)
                else context.getColor(R.color.widget_text_secondary)
            )
            rv.setTextColor(
                R.id.row_room,
                if (isPast) context.getColor(R.color.widget_text_past)
                else context.getColor(R.color.widget_accent)
            )
            rv.setInt(
                R.id.row_bar, "setBackgroundResource",
                if (isCurrent) R.drawable.widget_bar else R.drawable.widget_bar_past
            )
            rv.setInt(
                R.id.widget_row_root, "setBackgroundResource",
                if (isCurrent) R.drawable.widget_row_current else R.drawable.widget_row_plain
            )
            views.addView(R.id.widget_rows, rv)
        }

        val emptyText = if (rows.isEmpty()) {
            val tomorrow = TimeUtils.tomorrowIsoDay()
            val tomorrowLessons = ScheduleRepository.lessonsForDay(context, tomorrow)
            when {
                tomorrowLessons.isEmpty() -> "Пар нет"
                else -> "Пар нет. Завтра в ${tomorrowLessons.first().start} — ${tomorrowLessons.first().subject}"
            }
        } else if (upcoming.size > maxRows) {
            "ещё ${upcoming.size - maxRows} ${plural(upcoming.size - maxRows)}"
        } else ""

        if (emptyText.isBlank()) {
            views.setViewVisibility(R.id.widget_empty, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
            views.setTextViewText(R.id.widget_empty, emptyText)
        }

        // Клик по виджету открывает приложение
        views.setOnClickPendingIntent(R.id.widget_root, openApp(context))

        return views
    }

    private fun plural(n: Int): String {
        val mod10 = n % 10
        val mod100 = n % 100
        return when {
            mod10 == 1 && mod100 != 11 -> "пара"
            mod10 in 2..4 && mod100 !in 12..14 -> "пары"
            else -> "пар"
        }
    }
}
