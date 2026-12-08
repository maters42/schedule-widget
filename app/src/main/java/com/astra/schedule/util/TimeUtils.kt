package com.astra.schedule.util

import java.util.Calendar

object TimeUtils {

    /** "09:00" -> 540 минут */
    fun toMinutes(hhmm: String): Int {
        val clean = hhmm.trim().replace('.', ':')
        val parts = clean.split(':')
        if (parts.size < 2) return 0
        val h = parts[0].toIntOrNull() ?: return 0
        val m = parts[1].take(2).toIntOrNull() ?: 0
        return (h.coerceIn(0, 23)) * 60 + m.coerceIn(0, 59)
    }

    fun fromMinutes(total: Int): String {
        val t = ((total % 1440) + 1440) % 1440
        return "%02d:%02d".format(t / 60, t % 60)
    }

    /** "09:00–10:30" */
    fun range(start: String, end: String): String = "${start.trim()}–${end.trim()}"

    /** 90 -> "1 ч 30 мин", 45 -> "45 мин", 120 -> "2 ч" */
    fun duration(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        val h = m / 60
        val mm = m % 60
        return when {
            h == 0 -> "$mm мин"
            mm == 0 -> "$h ч"
            else -> "$h ч $mm мин"
        }
    }

    /** 540 -> "9:00" (компактно для виджета) */
    fun short(minutes: Int): String {
        val t = ((minutes % 1440) + 1440) % 1440
        return "${t / 60}:%02d".format(t % 60)
    }

    fun nowMinutes(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    /** 1..7, понедельник = 1 */
    fun todayIsoDay(): Int {
        val c = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) // 1=Sunday
        return if (c == Calendar.SUNDAY) 7 else c - 1
    }

    /** 1..7, завтра */
    fun tomorrowIsoDay(): Int = if (todayIsoDay() == 7) 1 else todayIsoDay() + 1

    val FULL_DAYS = arrayOf(
        "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
    )
    private val SHORT_DAYS = arrayOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    fun dayName(day: Int, short: Boolean = false): String {
        val i = (day - 1).coerceIn(0, 6)
        return if (short) SHORT_DAYS[i] else FULL_DAYS[i]
    }

    /** Разбор названия дня (рус/англ, сокращённо) в 1..7 или null */
    fun parseDay(text: String): Int? {
        val t = text.lowercase().replace(".", "").trim()
        val map = mapOf(
            "понедельник" to 1, "пон" to 1, "пн" to 1, "monday" to 1, "mon" to 1,
            "вторник" to 2, "вт" to 2, "tuesday" to 2, "tue" to 2,
            "среда" to 3, "сред" to 3, "ср" to 3, "wednesday" to 3, "wed" to 3,
            "четверг" to 4, "чет" to 4, "чт" to 4, "thursday" to 4, "thu" to 4,
            "пятница" to 5, "пят" to 5, "пт" to 5, "friday" to 5, "fri" to 5,
            "суббота" to 6, "суб" to 6, "сб" to 6, "saturday" to 6, "sat" to 6,
            "воскресенье" to 7, "воскр" to 7, "вс" to 7, "sunday" to 7, "sun" to 7
        )
        for ((key, value) in map) {
            if (t == key || t.startsWith("$key ") || t.startsWith("$key,")) return value
        }
        return null
    }
}
