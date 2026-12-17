package com.astra.schedule.data

import android.content.Context
import org.json.JSONArray
import java.util.Calendar

/**
 * Хранилище расписания в SharedPreferences (JSON).
 *
 * Дополнительно хранит:
 *  - опорную дату [anchor] — понедельник 1-й недели (мс);
 *  - ручное переопределение недели [weekOverride] (0 = авто);
 *  - выбранную группу [activeGroup] ("" = все группы).
 */
object ScheduleRepository {

    private const val PREFS = "schedule_prefs"
    private const val KEY_LESSONS = "lessons"
    private const val KEY_ANCHOR = "week_anchor"
    private const val KEY_OVERRIDE = "week_override"
    private const val KEY_GROUP = "active_group"
    private const val KEY_STYLE = "ui_style"
    private const val KEY_SHOW_TIME = "show_time"
    private const val KEY_STATUS_NOTIF = "status_notification"
    private const val KEY_REMINDERS = "reminders_enabled"
    private const val KEY_REMIND_LEAD = "reminder_lead"
    private const val KEY_NOTIF_ASKED = "notif_asked"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------ CRUD

    fun load(context: Context): List<Lesson> {
        val raw = prefs(context).getString(KEY_LESSONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Lesson.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, lessons: List<Lesson>) {
        val arr = JSONArray()
        lessons.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_LESSONS, arr.toString()).apply()
    }

    fun upsert(context: Context, lesson: Lesson): Lesson {
        val list = load(context).toMutableList()
        val result = if (lesson.id == 0L) {
            lesson.copy(id = (list.maxOfOrNull { it.id } ?: 0L) + 1L)
        } else lesson
        val idx = list.indexOfFirst { it.id == result.id }
        if (idx >= 0) list[idx] = result else list.add(result)
        save(context, list)
        return result
    }

    fun addAll(context: Context, lessons: List<Lesson>): Int {
        if (lessons.isEmpty()) return 0
        val list = load(context).toMutableList()
        var nextId = (list.maxOfOrNull { it.id } ?: 0L) + 1L
        lessons.forEach { list.add(it.copy(id = nextId++)) }
        save(context, list)
        return lessons.size
    }

    fun delete(context: Context, id: Long) {
        save(context, load(context).filterNot { it.id == id })
    }

    fun clear(context: Context) {
        save(context, emptyList())
    }

    // ------------------------------------------------------------ недели

    fun anchor(context: Context): Long = prefs(context).getLong(KEY_ANCHOR, 0L)

    fun setAnchor(context: Context, millis: Long) {
        prefs(context).edit().putLong(KEY_ANCHOR, millis).apply()
    }

    /** Если опорная дата не задана — считаем началом текущую неделю. */
    fun setDefaultAnchorIfMissing(context: Context) {
        if (anchor(context) > 0L) return
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val shift = if (dow == Calendar.SUNDAY) 6 else dow - 2
        cal.add(Calendar.DAY_OF_YEAR, -shift)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        setAnchor(context, cal.timeInMillis)
    }

    fun weekOverride(context: Context): Int = prefs(context).getInt(KEY_OVERRIDE, 0)

    fun setWeekOverride(context: Context, week: Int) {
        prefs(context).edit().putInt(KEY_OVERRIDE, week.coerceIn(0, 2)).apply()
    }

    fun isAutoWeek(context: Context): Boolean = weekOverride(context) == 0

    /** 1 или 2 — какая учебная неделя приходится на дату. */
    fun weekForMillis(context: Context, millis: Long): Int {
        val anchor = anchor(context)
        if (anchor <= 0L) return 1
        val days = Math.floorDiv(millis - anchor, 86_400_000L)
        val weekIndex = Math.floorDiv(days, 7L)
        return if (Math.floorMod(weekIndex, 2L) == 0L) 1 else 2
    }

    fun activeWeek(context: Context): Int {
        val ov = weekOverride(context)
        if (ov in 1..2) return ov
        return weekForMillis(context, System.currentTimeMillis())
    }

    // ------------------------------------------------------------ группы

    fun activeGroup(context: Context): String =
        prefs(context).getString(KEY_GROUP, "") ?: ""

    fun setActiveGroup(context: Context, group: String) {
        prefs(context).edit().putString(KEY_GROUP, group).apply()
    }

    fun groups(context: Context): List<String> =
        load(context)
            .mapNotNull { it.group.takeIf { g -> g.isNotBlank() } }
            .distinct()
            .sorted()

    // ------------------------------------------------------------ оформление

    fun style(context: Context): UiStyle =
        UiStyle.fromId(prefs(context).getString(KEY_STYLE, null))

    fun setStyle(context: Context, style: UiStyle) {
        prefs(context).edit().putString(KEY_STYLE, style.id).apply()
    }

    /** Показывать ли в виджете время пары и длительность (по умолчанию — да). */
    fun showTime(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_TIME, true)

    fun setShowTime(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_TIME, show).apply()
    }

    /** Постоянное уведомление «что идёт сейчас / что дальше». */
    fun statusNotification(context: Context): Boolean =
        prefs(context).getBoolean(KEY_STATUS_NOTIF, true)

    fun setStatusNotification(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_STATUS_NOTIF, on).apply()
    }

    /** Напоминания перед парой. */
    fun remindersEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REMINDERS, false)

    fun setRemindersEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_REMINDERS, on).apply()
    }

    /** За сколько минут до пары напоминать. */
    fun reminderLead(context: Context): Int =
        prefs(context).getInt(KEY_REMIND_LEAD, 10).coerceIn(1, 60)

    fun setReminderLead(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_REMIND_LEAD, minutes.coerceIn(1, 60)).apply()
    }

    /** Спрашивали ли уже разрешение на уведомления (Android 13+). */
    fun notifAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIF_ASKED, false)

    fun setNotifAsked(context: Context, asked: Boolean) {
        prefs(context).edit().putBoolean(KEY_NOTIF_ASKED, asked).apply()
    }

    // ------------------------------------------------------------ выборки

    private fun matches(lesson: Lesson, week: Int, group: String): Boolean {
        if (lesson.week != 0 && lesson.week != week) return false
        if (group.isNotBlank() && lesson.group.isNotBlank() && lesson.group != group) return false
        return true
    }

    fun lessonsForDay(context: Context, day: Int): List<Lesson> {
        val week = activeWeek(context)
        val group = activeGroup(context)
        return load(context)
            .filter { it.day == day && matches(it, week, group) }
            .sortedBy { it.startMin }
    }

    fun lessonsForDate(context: Context, millis: Long): List<Lesson> {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val day = if (dow == Calendar.SUNDAY) 7 else dow - 1
        val week = weekForMillis(context, millis)
        val group = activeGroup(context)
        return load(context)
            .filter { it.day == day && matches(it, week, group) }
            .sortedBy { it.startMin }
    }
}
