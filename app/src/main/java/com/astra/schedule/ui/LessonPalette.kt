package com.astra.schedule.ui

/**
 * Палитра для цветных меток пар и привычек.
 *
 * Цвета подобраны так, чтобы читаться и на чёрном фоне (Nothing, Detroit,
 * Cyberpunk), и на светлом Material You. 0 — «цвет темы».
 */
object LessonPalette {

    private val colors = intArrayOf(
        0,                      // 0 — цвет темы
        0xFFFF5A5F.toInt(),     // красный
        0xFFFFB020.toInt(),     // янтарный
        0xFF3DD68C.toInt(),     // зелёный
        0xFF4C8DFF.toInt(),     // синий
        0xFFB07CFF.toInt(),     // фиолетовый
        0xFF00D1D1.toInt(),     // циан
        0xFFFF7AC8.toInt()      // розовый
    )

    val size: Int get() = colors.size

    fun of(index: Int): Int = colors[index.coerceIn(0, colors.lastIndex)]

    /** Названия для диалога выбора цвета. */
    val names = arrayOf("Тема", "Красный", "Янтарь", "Зелёный", "Синий", "Фиолет", "Циан", "Розовый")
}
