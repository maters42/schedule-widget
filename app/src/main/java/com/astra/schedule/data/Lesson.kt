package com.astra.schedule.data

import com.astra.schedule.util.TimeUtils
import org.json.JSONObject

data class Lesson(
    val id: Long = 0L,
    val day: Int = 1,          // 1 = понедельник ... 7 = воскресенье
    val week: Int = 0,         // 0 = каждую неделю, 1 = только 1-я, 2 = только 2-я
    val group: String = "",    // "" = для всех групп / не указана
    val start: String = "09:00",
    val end: String = "10:30",
    val subject: String = "",
    val room: String = "",
    val teacher: String = "",
    val type: String = ""
) {
    val startMin: Int get() = TimeUtils.toMinutes(start)
    val endMin: Int get() = TimeUtils.toMinutes(end)
    val durationMin: Int get() = (endMin - startMin).coerceAtLeast(0)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("day", day)
        put("week", week)
        put("group", group)
        put("start", start)
        put("end", end)
        put("subject", subject)
        put("room", room)
        put("teacher", teacher)
        put("type", type)
    }

    companion object {
        fun fromJson(o: JSONObject) = Lesson(
            id = o.optLong("id", 0L),
            day = o.optInt("day", 1).coerceIn(1, 7),
            week = o.optInt("week", 0).coerceIn(0, 2),
            group = o.optString("group", ""),
            start = o.optString("start", "09:00"),
            end = o.optString("end", "10:30"),
            subject = o.optString("subject", ""),
            room = o.optString("room", ""),
            teacher = o.optString("teacher", ""),
            type = o.optString("type", "")
        )
    }
}
