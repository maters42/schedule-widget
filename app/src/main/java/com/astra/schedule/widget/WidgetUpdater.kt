package com.astra.schedule.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.astra.schedule.MainActivity
import com.astra.schedule.R
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.util.TimeUtils
import java.io.File
import java.util.Date

/**
 * Построение содержимого виджета и обновление всех экземпляров.
 *
 * Список пар отдаётся через [ScheduleWidgetService] (ListView + RemoteViewsService),
 * поэтому пары можно прокручивать, а высота виджета может быть небольшой.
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
            for (id in ids) update(context, mgr, id)
            runCatching { WidgetScheduler.schedule(context) }
            // Уведомление о паре и напоминания живут отдельно от виджета:
            // обновляем их даже если виджетов на экране нет.
            runCatching { com.astra.schedule.notify.LessonNotifier.update(context) }
            runCatching { com.astra.schedule.notify.ReminderScheduler.reschedule(context) }
            runCatching {
                com.astra.schedule.notify.HabitReminderScheduler.reschedule(context, force = false)
            }
        } catch (t: Throwable) {
            logCrash(context, t)
        }
    }

    fun update(context: Context, mgr: AppWidgetManager, widgetId: Int) {
        val views = try {
            build(context, widgetId)
        } catch (t: Throwable) {
            logCrash(context, t)
            fallback(context)
        }
        try {
            mgr.updateAppWidget(widgetId, views)
            notifyRows(context, mgr, widgetId)
        } catch (t: Throwable) {
            logCrash(context, t)
        }
    }

    /**
     * Сообщаем хосту, что данные списка поменялись.
     *
     * Некоторые лаунчеры обрабатывают обновление RemoteViews и уведомление
     * об изменении данных в разных порядках — повтор через мгновение
     * гарантирует, что список перечитается уже с новым адаптером.
     */
    private fun notifyRows(context: Context, mgr: AppWidgetManager, widgetId: Int) {
        runCatching { mgr.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_rows) }
        runCatching {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                runCatching { mgr.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_rows) }
            }, 450L)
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

    private fun openApp(context: Context, mutable: Boolean = false): PendingIntent {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        flags = flags or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, 0, openIntent, flags)
    }

    private fun build(context: Context, widgetId: Int): RemoteViews {
        val style = WidgetStyle.of(ScheduleRepository.style(context))
        val showTime = ScheduleRepository.showTime(context)
        val views = RemoteViews(context.packageName, style.layout)
        val today = TimeUtils.todayIsoDay()
        val now = TimeUtils.nowMinutes()

        val todayLessons = ScheduleRepository.lessonsForDay(context, today)
        val current = todayLessons.firstOrNull { now >= it.startMin && now < it.endMin }
        val upcoming = todayLessons.filter { it.endMin > now }

        // Снимок для списка: фабрика строк покажет ровно эти данные.
        WidgetData.publish(
            todayLessons,
            ScheduleRepository.style(context).id,
            ScheduleRepository.activeWeek(context),
            ScheduleRepository.activeGroup(context)
        )

        // Шапка: день, неделя и короткая подсказка.
        val week = ScheduleRepository.activeWeek(context)
        val titleText = "${TimeUtils.dayName(today, short = true)} · $week нед"
        views.setTextViewText(
            R.id.widget_title,
            style.titlePrefix + if (style.titleUppercase) titleText.uppercase() else titleText
        )

        // Часы — как в обычных виджетах; TextClock сам тикает каждую минуту,
        // поэтому виджет не нужно будить ради смены времени.
        val clockVisibility = if (showTime) View.VISIBLE else View.GONE
        views.setViewVisibility(R.id.widget_clock, clockVisibility)
        if (style.ghostClock) {
            views.setViewVisibility(R.id.widget_clock_cyan, clockVisibility)
            views.setViewVisibility(R.id.widget_clock_red, clockVisibility)
        }

        val badge: String = when {
            current != null -> "−${(current.endMin - now).coerceAtLeast(0)} мин"
            upcoming.isNotEmpty() -> "+${(upcoming.first().startMin - now).coerceAtLeast(0)} мин"
            else -> ""
        }
        if (badge.isBlank()) {
            views.setViewVisibility(R.id.widget_badge, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_badge, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_badge,
                if (style.uppercase) badge.uppercase() else badge
            )
        }

        // Текст для пустого списка (setEmptyView показывает его, когда пар нет).
        val emptyText = if (todayLessons.isEmpty()) {
            val tomorrow = TimeUtils.tomorrowIsoDay()
            val tomorrowLessons = ScheduleRepository.lessonsForDay(context, tomorrow)
            if (tomorrowLessons.isEmpty()) {
                "Пар нет"
            } else {
                "Пар нет. Завтра в ${tomorrowLessons.first().start} — ${tomorrowLessons.first().subject}"
            }
        } else {
            "На сегодня пар больше нет"
        }
        views.setTextViewText(
            R.id.widget_empty,
            if (style.uppercase) emptyText.uppercase() else emptyText
        )

        // Прокручиваемый список пар. Адрес адаптера содержит версию данных:
        // при изменении содержимого хост пересоздаёт адаптер, а не оставляет
        // закешированные (возможно пустые) строки.
        val adapterIntent = Intent(context, ScheduleWidgetService::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            data = Uri.parse("astra://widget/$widgetId/r${WidgetData.revision}")
        }
        views.setRemoteAdapter(R.id.widget_rows, adapterIntent)
        views.setEmptyView(R.id.widget_rows, R.id.widget_empty)
        views.setPendingIntentTemplate(R.id.widget_rows, openApp(context, mutable = true))

        // Клик по шапке/фону открывает приложение.
        views.setOnClickPendingIntent(R.id.widget_root, openApp(context))

        return views
    }
}
