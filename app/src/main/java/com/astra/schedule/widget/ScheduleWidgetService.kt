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

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        now = TimeUtils.nowMinutes()
        lessons = runCatching {
            ScheduleRepository.lessonsForDay(context, TimeUtils.todayIsoDay())
        }.getOrDefault(emptyList())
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
        val rv = RemoteViews(context.packageName, R.layout.widget_row)
        val row = lessons.getOrNull(position) ?: return rv

        val isCurrent = now >= row.startMin && now < row.endMin
        val isPast = row.endMin <= now

        rv.setTextViewText(R.id.row_main, row.subject.ifBlank { "Пара" })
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
            rv.setTextViewText(R.id.row_room, roomText)
        }

        rv.setTextColor(
            R.id.row_main,
            if (isPast) context.getColor(R.color.widget_text_past)
            else context.getColor(R.color.widget_text)
        )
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

        // Данные строки «дополняют» общий PendingIntent списка (setPendingIntentTemplate).
        rv.setOnClickFillInIntent(
            R.id.widget_row_root,
            Intent().apply {
                data = Uri.parse("astra://lesson/${row.id}")
                putExtra("lesson_id", row.id)
            }
        )
        return rv
    }
}
