package com.astra.schedule.widget

import com.astra.schedule.data.Lesson

/**
 * Снимок данных для списка пар в виджете.
 *
 * Раньше фабрика строк сама читала репозиторий: список мог остаться старым,
 * если хост не пересоздавал адаптер, и в виджете было «пусто» до смены стиля.
 * Теперь обновление виджета один раз считает данные и кладёт их сюда, а
 * [ScheduleWidgetService] просто показывает снимок. Версия меняется только
 * при изменении содержимого — по ней строится адрес адаптера, и хост
 * гарантированно пересобирает список.
 */
internal object WidgetData {

    @Volatile
    var snapshot: List<Lesson> = emptyList()
        private set

    /** Растёт при каждом изменении содержимого (пары, неделя, группа, стиль). */
    @Volatile
    var revision: Int = 0
        private set

    private var lastKey: Int = 0

    fun publish(lessons: List<Lesson>, styleId: String, week: Int, group: String) {
        val key = buildString {
            append(styleId).append('|').append(week).append('|').append(group).append('|')
            lessons.forEach {
                append(it.id).append(',').append(it.day).append(',').append(it.start)
                    .append(',').append(it.end).append(',').append(it.subject)
                    .append(',').append(it.room).append(',').append(it.teacher).append(',')
                    .append(it.type).append(';')
            }
        }.hashCode()
        snapshot = lessons
        if (key != lastKey) {
            lastKey = key
            revision++
        }
    }
}
