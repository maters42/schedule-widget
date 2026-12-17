package com.astra.schedule.data

import org.json.JSONObject

/**
 * Привычка: ежедневная отметка «сделано» и, по желанию, напоминание.
 * Отметки хранятся отдельно в виде набора дат `id@yyyy-MM-dd`.
 */
data class Habit(
    val id: Long = 0L,
    val name: String = "",
    val time: String = "",   // "" = без напоминания, иначе "20:00"
    val color: Int = 0       // 0 = цвет темы, 1..7 = палитра
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("time", time)
        put("color", color)
    }

    companion object {
        fun fromJson(o: JSONObject) = Habit(
            id = o.optLong("id", 0L),
            name = o.optString("name", ""),
            time = o.optString("time", ""),
            color = o.optInt("color", 0).coerceIn(0, 7)
        )
    }
}
