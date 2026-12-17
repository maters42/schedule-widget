package com.astra.schedule.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.astra.schedule.R
import com.astra.schedule.data.Lesson
import com.astra.schedule.data.ScheduleRepository
import com.astra.schedule.util.TimeUtils

/**
 * Данные для прокручиваемого списка пар в виджете.
 *
 * AppWidget-виджет сам по себе не умеет обновлять отдельные строки, поэтому список
 * отдаётся через [RemoteViewsService] — это штатный механизм «коллекционных» виджетов.
 */
class ScheduleWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ScheduleRowFactory(applicationContext)
}

class ScheduleRowFactory(private val context: Context) :
    RemoteViewsService.RemoteViewsFactory {

    private var lessons: List<Lesson> = emptyList()
    private var now: Int = TimeUtils.nowMinutes()
    private var style: WidgetStyle = WidgetStyle.of(ScheduleRepository.style(context))

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        now = TimeUtils.nowMinutes()
        style = WidgetStyle.of(ScheduleRepository.style(context))
        // Данные приходят снимком из WidgetUpdater: список и шапка виджета
        // всегда показывают одно и то же. Репозиторий читаем только если
        // снимка ещё нет (например, процесс перезапущен хостом).
        val snapshot = WidgetData.snapshot
        lessons = if (snapshot.isNotEmpty()) {
            snapshot
        } else {
            runCatching {
                ScheduleRepository.lessonsForDay(context, TimeUtils.todayIsoDay())
            }.getOrDefault(emptyList())
        }
    }

    override fun onDestroy() {
        lessons = emptyList()
    }

    override fun getCount(): Int = lessons.size

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = lessons[position].id

    override fun hasStableIds(): Boolean = true

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewAt(position: Int): RemoteViews {
        // Строка всегда возвращается хоть с какими-то данными: если один элемент
        // не удалось заполнить (например, в layout нет какого-то id), список
        // всё равно покажет остальные пары, а не пустое место.
        val rv = RemoteViews(context.packageName, style.rowLayout)
        runCatching { bind(rv, position) }
        return rv
    }

    private fun bind(rv: RemoteViews, position: Int) {
        val row = lessons.getOrNull(position) ?: return

        val isCurrent = now >= row.startMin && now < row.endMin
        val isPast = row.endMin <= now

        if (style.numberedRows) {
            rv.setTextViewText(R.id.row_index, (position + 1).toString().padStart(2, '0'))
        }

        val subject = row.subject.ifBlank { "Пара" }
        rv.setTextViewText(
            R.id.row_main,
            if (style.uppercase) subject.uppercase() else subject
        )
        rv.setTextViewText(
            R.id.row_info,
            TimeUtils.range(row.start, row.end) + " · " + TimeUtils.duration(row.durationMin)
        )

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
            val roomLabel = if (style.uppercase) roomText.uppercase() else roomText
            rv.setTextViewText(
                R.id.row_room,
                if (style.bracketRoom) "[$roomLabel]" else roomLabel
            )
        }

        val mainColor = context.getColor(if (isPast) style.textPast else style.text)
        val infoColor = context.getColor(if (isPast) style.textPast else style.textSecondary)
        val roomColor = context.getColor(if (isPast) style.textPast else style.accent)
        rv.setTextColor(R.id.row_main, mainColor)
        rv.setTextColor(R.id.row_info, infoColor)
        rv.setTextColor(R.id.row_room, roomColor)

        rv.setInt(
            R.id.row_bar, "setBackgroundResource",
            if (isCurrent) style.bar else style.barPast
        )
        rv.setInt(
            R.id.widget_row_root, "setBackgroundResource",
            if (isCurrent) style.rowCurrent else style.rowPlain
        )

        // Данные строки «дополняют» общий PendingIntent списка (setPendingIntentTemplate).
        rv.setOnClickFillInIntent(
            R.id.widget_row_root,
            Intent().apply {
                data = Uri.parse("astra://lesson/${row.id}")
                putExtra("lesson_id", row.id)
            }
        )
    }
}
