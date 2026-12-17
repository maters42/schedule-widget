package com.astra.schedule.data

import android.content.Context
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Хранилище расписания, домашних заданий и привычек в SharedPreferences (JSON).
 *
 * Дополнительно хранит:
 *  - опорную дату [anchor] — понедельник 1-й недели (мс);
 *  - ручное переопределение недели [weekOverride] (0 = авто);
 *  - длину цикла недель [cycleWeeks] (2..4);
 *  - выбранную группу [activeGroup] ("" = все группы).
 */
object ScheduleRepository {

    private const val PREFS = "schedule_prefs"
    private const val KEY_LESSONS = "lessons"
    private const val KEY_ANCHOR = "week_anchor"
    private const val KEY_OVERRIDE = "week_override"
    private const val KEY_CYCLE = "cycle_weeks"
    private const val KEY_GROUP = "active_group"
    private const val KEY_STYLE = "ui_style"
    private const val KEY_SHOW_TIME = "show_time"
    private const val KEY_STATUS_NOTIF = "status_notification"
    private const val KEY_REMINDERS = "reminders_enabled"
    private const val KEY_REMIND_LEAD = "reminder_lead"
    private const val KEY_NOTIF_ASKED = "notif_asked"
    private const val KEY_HOMEWORK = "homework"
    private const val KEY_HABITS = "habits"
    private const val KEY_HABIT_MARKS = "habit_marks"
    private const val KEY_HABIT_REMINDERS = "habit_reminders"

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

    /** Сколько недель в цикле: 2 (числитель/знаменатель), 3 или 4. */
    fun cycleWeeks(context: Context): Int =
        prefs(context).getInt(KEY_CYCLE, 2).coerceIn(2, 4)

    fun setCycleWeeks(context: Context, weeks: Int) {
        prefs(context).edit().putInt(KEY_CYCLE, weeks.coerceIn(2, 4)).apply()
    }

    fun weekOverride(context: Context): Int = prefs(context).getInt(KEY_OVERRIDE, 0)

    fun setWeekOverride(context: Context, week: Int) {
        prefs(context).edit().putInt(KEY_OVERRIDE, week.coerceIn(0, 4)).apply()
    }

    fun isAutoWeek(context: Context): Boolean = weekOverride(context) == 0

    /** 1..cycleWeeks — какая учебная неделя приходится на дату. */
    fun weekForMillis(context: Context, millis: Long): Int {
        val anchor = anchor(context)
        if (anchor <= 0L) return 1
        val days = Math.floorDiv(millis - anchor, 86_400_000L)
        val weekIndex = Math.floorDiv(days, 7L)
        val cycle = cycleWeeks(context).toLong()
        return (Math.floorMod(weekIndex, cycle) + 1L).toInt()
    }

    fun activeWeek(context: Context): Int {
        val ov = weekOverride(context)
        if (ov in 1..cycleWeeks(context)) return ov
        return weekForMillis(context, System.currentTimeMillis())
    }

    /** Подпись недели: «1-я неделя» или «1 из 2». */
    fun weekLabel(context: Context, week: Int): String =
        if (cycleWeeks(context) == 2) "$week неделя" else "$week / ${cycleWeeks(context)}"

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

    /** Предметы — для подсказок при вводе домашки и быстрого создания пары. */
    fun subjects(context: Context): List<String> =
        load(context).map { it.subject.trim() }.filter { it.isNotBlank() }.distinct().sorted()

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

    /** Напоминания о привычках. */
    fun habitReminders(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HABIT_REMINDERS, true)

    fun setHabitReminders(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_HABIT_REMINDERS, on).apply()
    }

    /** Спрашивали ли уже разрешение на уведомления (Android 13+). */
    fun notifAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIF_ASKED, false)

    fun setNotifAsked(context: Context, asked: Boolean) {
        prefs(context).edit().putBoolean(KEY_NOTIF_ASKED, asked).apply()
    }

    // ------------------------------------------------------------ домашка

    fun loadHomework(context: Context): List<Homework> {
        val raw = prefs(context).getString(KEY_HOMEWORK, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Homework.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun saveHomework(context: Context, items: List<Homework>) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_HOMEWORK, arr.toString()).apply()
    }

    fun upsertHomework(context: Context, item: Homework): Homework {
        val list = loadHomework(context).toMutableList()
        val result = if (item.id == 0L) {
            item.copy(id = (list.maxOfOrNull { it.id } ?: 0L) + 1L)
        } else item
        val idx = list.indexOfFirst { it.id == result.id }
        if (idx >= 0) list[idx] = result else list.add(result)
        saveHomework(context, list)
        return result
    }

    fun deleteHomework(context: Context, id: Long) {
        saveHomework(context, loadHomework(context).filterNot { it.id == id })
    }

    fun setHomeworkDone(context: Context, id: Long, done: Boolean) {
        saveHomework(
            context,
            loadHomework(context).map { if (it.id == id) it.copy(done = done) else it }
        )
    }

    /** Сначала невыполненные и по сроку, выполненные — в конце. */
    fun sortedHomework(context: Context): List<Homework> =
        loadHomework(context).sortedWith(
            compareBy<Homework> { it.done }
                .thenBy { if (it.due > 0L) it.due else Long.MAX_VALUE / 2 }
                .thenBy { it.subject.lowercase() }
        )

    // ------------------------------------------------------------ привычки

    fun loadHabits(context: Context): List<Habit> {
        val raw = prefs(context).getString(KEY_HABITS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Habit.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun saveHabits(context: Context, items: List<Habit>) {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_HABITS, arr.toString()).apply()
    }

    fun upsertHabit(context: Context, habit: Habit): Habit {
        val list = loadHabits(context).toMutableList()
        val result = if (habit.id == 0L) {
            habit.copy(id = (list.maxOfOrNull { it.id } ?: 0L) + 1L)
        } else habit
        val idx = list.indexOfFirst { it.id == result.id }
        if (idx >= 0) list[idx] = result else list.add(result)
        saveHabits(context, list)
        return result
    }

    fun deleteHabit(context: Context, id: Long) {
        saveHabits(context, loadHabits(context).filterNot { it.id == id })
        val marks = habitMarks(context).filterNot { it.startsWith("$id@") }.toSet()
        saveHabitMarks(context, marks)
    }

    fun habitMarks(context: Context): Set<String> {
        val raw = prefs(context).getString(KEY_HABIT_MARKS, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                .toSet()
        }.getOrDefault(emptySet())
    }

    fun saveHabitMarks(context: Context, marks: Set<String>) {
        val arr = JSONArray()
        marks.forEach { arr.put(it) }
        prefs(context).edit().putString(KEY_HABIT_MARKS, arr.toString()).apply()
    }

    fun isHabitDone(context: Context, habitId: Long, day: Calendar = Calendar.getInstance()): Boolean =
        habitMarks(context).contains("$habitId@${isoDate(day)}")

    fun toggleHabit(context: Context, habitId: Long, day: Calendar = Calendar.getInstance()): Boolean {
        val key = "$habitId@${isoDate(day)}"
        val marks = habitMarks(context).toMutableSet()
        val nowDone = if (marks.contains(key)) {
            marks.remove(key)
            false
        } else {
            marks.add(key)
            true
        }
        saveHabitMarks(context, marks)
        return nowDone
    }

    /** Сколько дней подряд отмечено, считая сегодня (или вчера, если сегодня ещё нет). */
    fun habitStreak(context: Context, habitId: Long): Int {
        val marks = habitMarks(context)
        val cal = Calendar.getInstance()
        if (!marks.contains("$habitId@${isoDate(cal)}")) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        var streak = 0
        // Ограничение на всякий случай: не больше пяти лет истории.
        while (streak < 1825 && marks.contains("$habitId@${isoDate(cal)}")) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }

    /** Отметки за последние [days] дней: true = выполнено. */
    fun habitHistory(context: Context, habitId: Long, days: Int): List<Boolean> {
        val marks = habitMarks(context)
        val cal = Calendar.getInstance()
        val result = ArrayList<Boolean>(days)
        for (i in days - 1 downTo 0) {
            val day = Calendar.getInstance().apply {
                timeInMillis = cal.timeInMillis
                add(Calendar.DAY_OF_YEAR, -i)
            }
            result.add(marks.contains("$habitId@${isoDate(day)}"))
        }
        return result
    }

    fun isoDate(cal: Calendar = Calendar.getInstance()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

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

    /** Экзамены и зачёты: пары с соответствующим типом. */
    fun exams(context: Context): List<Lesson> {
        val week = activeWeek(context)
        val group = activeGroup(context)
        return load(context)
            .filter { matches(it, week, group) }
            .filter {
                val t = it.type.lowercase()
                t.contains("экзам") || t.contains("зачёт") || t.contains("зачет")
            }
            .sortedWith(compareBy({ it.day }, { it.startMin }))
    }
}
