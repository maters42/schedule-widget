package com.astra.schedule.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Резервная копия в JSON: пары, домашние задания, привычки и отметки.
 *
 * Поля `homework` / `habits` / `marks` появились в версии 2. Если их нет
 * (старый файл), при импорте соответствующие данные не трогаются — так
 * копия двухлетней давности не стирает свежие домашки.
 */
object ScheduleBackup {

    private const val VERSION = 2

    /** Разобранный файл. `null` — поле отсутствовало в копии. */
    data class Backup(
        val lessons: List<Lesson>,
        val homework: List<Homework>? = null,
        val habits: List<Habit>? = null,
        val marks: Set<String>? = null,
        val cycleWeeks: Int? = null
    )

    fun toJson(context: Context): String {
        val root = JSONObject()
        root.put("app", "schedule-widget")
        root.put("version", VERSION)
        root.put("anchor", ScheduleRepository.anchor(context))
        root.put("exported_at", System.currentTimeMillis())
        root.put("cycle_weeks", ScheduleRepository.cycleWeeks(context))

        val lessons = JSONArray()
        ScheduleRepository.load(context).forEach { lessons.put(it.toJson()) }
        root.put("lessons", lessons)

        val homework = JSONArray()
        ScheduleRepository.loadHomework(context).forEach { homework.put(it.toJson()) }
        root.put("homework", homework)

        val habits = JSONArray()
        ScheduleRepository.loadHabits(context).forEach { habits.put(it.toJson()) }
        root.put("habits", habits)

        val marks = JSONArray()
        ScheduleRepository.habitMarks(context).forEach { marks.put(it) }
        root.put("habit_marks", marks)

        return root.toString(2)
    }

    /**
     * Читает копию. Бросает исключение, если файл не похож на бэкап —
     * вызывающая сторона показывает ошибку пользователю.
     */
    fun parse(text: String): Backup {
        val root = JSONObject(text)
        val arr = root.optJSONArray("lessons") ?: throw IllegalArgumentException("no lessons")
        val lessons = ArrayList<Lesson>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            lessons.add(Lesson.fromJson(obj))
        }

        val homework = root.optJSONArray("homework")?.let { list ->
            (0 until list.length()).mapNotNull { i ->
                list.optJSONObject(i)?.let { Homework.fromJson(it) }
            }
        }

        val habits = root.optJSONArray("habits")?.let { list ->
            (0 until list.length()).mapNotNull { i ->
                list.optJSONObject(i)?.let { Habit.fromJson(it) }
            }
        }

        val marks = root.optJSONArray("habit_marks")?.let { list ->
            (0 until list.length()).mapNotNull { i ->
                list.optString(i).takeIf { it.isNotBlank() }
            }.toSet()
        }

        val cycle = if (root.has("cycle_weeks")) {
            root.optInt("cycle_weeks", 2).coerceIn(2, 4)
        } else null

        return Backup(
            lessons = lessons,
            homework = homework,
            habits = habits,
            marks = marks,
            cycleWeeks = cycle
        )
    }

    /**
     * Применяет копию. В режиме «Заменить» перезаписываются все сущности,
     * которые есть в файле; «Добавить» добавляет только пары (домашки и
     * привычки имеют собственные id, поэтому простое сложение дало бы дубли).
     */
    fun restore(context: Context, backup: Backup, replace: Boolean) {
        if (replace) {
            ScheduleRepository.save(context, backup.lessons)
            backup.homework?.let { ScheduleRepository.saveHomework(context, it) }
            backup.habits?.let { ScheduleRepository.saveHabits(context, it) }
            backup.marks?.let { ScheduleRepository.saveHabitMarks(context, it) }
            backup.cycleWeeks?.let { ScheduleRepository.setCycleWeeks(context, it) }
        } else {
            ScheduleRepository.addAll(context, backup.lessons)
        }
    }
}
