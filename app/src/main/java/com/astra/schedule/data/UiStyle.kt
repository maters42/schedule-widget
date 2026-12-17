package com.astra.schedule.data

/**
 * Оформление приложения и виджета.
 *
 * Стиль хранится в SharedPreferences, поэтому его читают и активити, и виджет.
 */
enum class UiStyle(val id: String) {
    NOTHING("nothing"),
    DETROIT("detroit"),
    CYBERPUNK("cyberpunk"),
    MATERIAL("material");

    companion object {
        fun fromId(id: String?): UiStyle =
            entries.firstOrNull { it.id == id } ?: NOTHING
    }
}
