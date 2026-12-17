package com.astra.schedule.data

import org.json.JSONObject

/** Домашнее задание: можно привязать к предмету и сроку сдачи. */
data class Homework(
    val id: Long = 0L,
    val subject: String = "",
    val task: String = "",
    val due: Long = 0L,        // мс; 0 = без срока
    val done: Boolean = false,
    val lessonId: Long = 0L    // 0 = не привязано к конкретной паре
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("subject", subject)
        put("task", task)
        put("due", due)
        put("done", done)
        put("lessonId", lessonId)
    }

    companion object {
        fun fromJson(o: JSONObject) = Homework(
            id = o.optLong("id", 0L),
            subject = o.optString("subject", ""),
            task = o.optString("task", ""),
            due = o.optLong("due", 0L),
            done = o.optBoolean("done", false),
            lessonId = o.optLong("lessonId", 0L)
        )
    }
}
