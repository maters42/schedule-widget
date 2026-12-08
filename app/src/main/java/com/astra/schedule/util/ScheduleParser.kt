package com.astra.schedule.util

import com.astra.schedule.data.Lesson

/**
 * Разбор расписания, вставленного текстом.
 * Поддерживает строки вида:
 *   09:00-10:30 Математический анализ ауд. 305
 *   08:30–10:00 Физика, 412
 *   3. История 10:40 - 12:10 каб. 12 Иванов
 * и заголовки дней: «Понедельник», «ПН», «Вторник, 03.09» и т.п.
 */
object ScheduleParser {

    private val timeRange = Regex(
        """(\d{1,2}[:.]\d{2})\s*[-–—−]\s*(\d{1,2}[:.]\d{2})"""
    )
    private val singleTime = Regex("""(\d{1,2}[:.]\d{2})""")
    private val roomRegex = Regex(
        """(?i)(?:ауд\.?|аудитория|каб\.?|кабинет|а\.)\s*([0-9A-Za-zА-Яа-я\-/]{1,10})"""
    )
    private val trailingRoom = Regex("""(?<![\d:])([0-9]{1,4}[A-Za-zА-Яа-я]?)\s*$""")
    private val teacherRegex = Regex(
        """([А-ЯЁ][а-яё]+\s+[А-ЯЁ]\.\s?[А-ЯЁ]\.|[А-ЯЁ][а-яё]+\s+[А-ЯЁ][а-яё]+)"""
    )
    private val leadingNumber = Regex("""^\s*\d{1,2}[.)]\s*""")

    fun parse(text: String, defaultDay: Int): List<Lesson> {
        val result = mutableListOf<Lesson>()
        var currentDay = defaultDay

        for (rawLine in text.lines()) {
            var line = rawLine.trim().replace('\u00A0', ' ')
            if (line.isEmpty()) continue

            val day = TimeUtils.parseDay(line)
            if (day != null && !timeRange.containsMatchIn(line)) {
                currentDay = day
                continue
            }

            var start: String
            var end: String
            val rangeMatch = timeRange.find(line)
            if (rangeMatch != null) {
                start = normalizeTime(rangeMatch.groupValues[1])
                end = normalizeTime(rangeMatch.groupValues[2])
                line = line.removeRange(rangeMatch.range).trim()
            } else {
                // Попытка разобрать строку без диапазона: «09:00 Математика»
                val single = singleTime.find(line) ?: continue
                start = normalizeTime(single.groupValues[1])
                end = TimeUtils.fromMinutes(TimeUtils.toMinutes(start) + 90)
                line = line.removeRange(single.range).trim()
            }

            line = leadingNumber.replace(line, "").trim().trim(',', '-', '–', '—', ':', ';').trim()
            if (line.isEmpty()) continue

            var room = ""
            roomRegex.find(line)?.let {
                room = it.groupValues[1].trim()
                line = line.removeRange(it.range).trim()
            }
            if (room.isEmpty()) {
                trailingRoom.find(line)?.let {
                    room = it.groupValues[1].trim()
                    line = line.removeRange(it.range).trim()
                }
            }

            var teacher = ""
            teacherRegex.find(line)?.let {
                teacher = it.value.trim()
                line = line.removeRange(it.range).trim()
            }

            val subject = line.trim().trim(',', '-', '–', '—', ':', ';').trim()
            if (subject.isEmpty() && room.isEmpty()) continue

            result += Lesson(
                day = currentDay,
                start = start,
                end = end,
                subject = subject.ifEmpty { "Пара" },
                room = room,
                teacher = teacher
            )
        }
        return result
    }

    private fun normalizeTime(value: String): String =
        TimeUtils.fromMinutes(TimeUtils.toMinutes(value))
}
