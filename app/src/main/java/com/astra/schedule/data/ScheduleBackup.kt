package com.astra.schedule.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Резервная копия расписания в JSON.
 *
 * Формат намеренно простой и читаемый: версия, опорная дата недели и массив
 * пар. Такой файл можно сохранить в облако/на почту и восстановить на другом
 * устройстве — все данные лежат в одном текстовом файле.
 */
object ScheduleBackup {

    private const val VERSION = 1

    fun toJson(context: Context): String {
        val root = JSONObject()
        root.put("app", "schedule-widget")
        root.put("version", VERSION)
        root.put("anchor", ScheduleRepository.anchor(context))
        root.put("exported_at", System.currentTimeMillis())

        val arr = JSONArray()
        ScheduleRepository.load(context).forEach { arr.put(it.toJson()) }
        root.put("lessons", arr)
        return root.toString(2)
    }

    /**
     * Читает копию и возвращает пары. Бросает исключение, если файл не похож
     * на бэкап — вызывающая сторона показывает ошибку пользователю.
     */
    fun fromJson(text: String): List<Lesson> {
        val root = JSONObject(text)
        val arr = root.optJSONArray("lessons") ?: throw IllegalArgumentException("no lessons")
        val result = ArrayList<Lesson>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            result.add(Lesson.fromJson(obj))
        }
        return result
    }

    fun restore(context: Context, lessons: List<Lesson>, replace: Boolean) {
        if (replace) ScheduleRepository.save(context, lessons)
        else ScheduleRepository.addAll(context, lessons)
    }
}
