package com.astra.schedule.util

import com.astra.schedule.data.Lesson
import java.util.Calendar

/**
 * Превращает строки .xlsx в пары.
 *
 * Поддерживаются две раскладки, определяемые автоматически и настраиваемые вручную:
 *  - GRID  — дни недели по столбцам (в строке [dayRow]), время по строкам (столбец [timeCol]);
 *  - TABLE — по одной паре в строке, колонки заданы в [cols].
 *
 * Время понимает: «09:00-10:30», «9.00–10.30», «09:00» (конец = +90 мин),
 * номер пары 1..8 (типовая сетка звонков) и Excel-время (доля суток).
 */
object XlsxScheduleMapper {

    enum class Mode { GRID, TABLE, ROWS, WEEKS }

    data class Cols(
        val day: Int? = null,
        val time: Int? = null,
        val start: Int? = null,
        val end: Int? = null,
        val pair: Int? = null,
        val subject: Int? = null,
        val room: Int? = null,
        val teacher: Int? = null,
        val type: Int? = null
    )

    data class ImportConfig(
        val mode: Mode = Mode.TABLE,
        val dayRow: Int = -1,   // для GRID: индекс строки с названиями дней
        val timeCol: Int = -1,  // для GRID: индекс столбца со временем
        val dayCol: Int = -1,   // для ROWS: индекс столбца с днями
        val timeRow: Int = -1,  // для ROWS: индекс строки со временем
        val cols: Cols = Cols(),
        val headerRow: Int = -1 // для TABLE: индекс строки-шапки
    )

    val bellTimes = listOf(
        "08:30" to "10:00",
        "10:10" to "11:40",
        "12:10" to "13:40",
        "13:50" to "15:20",
        "15:30" to "17:00",
        "17:10" to "18:40",
        "18:50" to "20:20",
        "20:30" to "22:00"
    )

    private val headerKeywords = listOf(
        "предмет", "дисциплин", "время", "аудитор", "преподав", "день", "пара",
        "кабинет", "тип", "группа", "дата", "урок", "занятие"
    )

    private val rangeRegex = Regex("""(\d{1,2}[:.]\d{2})\s*[-–—−]\s*(\d{1,2}[:.]\d{2})""")
    /** «830-1000», «9-10.30» и т.п. */
    private val compactRangeRegex = Regex("""(?<!\d)(\d{3,4})\s*[-–—−]\s*(\d{3,4})(?!\d)""")
    private val singleTimeRegex = Regex("""(?<!\d)(\d{1,2}[:.]\d{2})(?!\d)""")
    private val dateRegex = Regex("""(\d{1,2})[./](\d{1,2})(?:[./](\d{2,4}))?""")
    private val roomRegex = Regex(
        """(?i)(?:ауд\.?|аудитория|каб\.?|кабинет|лаб\.?|лаборатория)\s*([0-9]{1,4}[A-Za-zА-Яа-я]?(?:[/\-][0-9]{1,4})?)"""
    )
    private val bareRoomRegex = Regex("""(?i)^(?:[0-9]{1,4}[A-Za-zА-Яа-я]?|спортзал|актовый зал|лаборатория)$""")
    private val teacherRegex = Regex(
        """([А-ЯЁ][а-яё]+[ \t]+[А-ЯЁ]\.[ \t]?[А-ЯЁ]\.|[А-ЯЁ][а-яё]+[ \t]+[А-ЯЁ][а-яё]+(?:[ \t]+[А-ЯЁ][а-яё]+)?)"""
    )
    private val typeRegex = Regex(
        """(?i)\b(лекц\w*|практик\w*|лабораторн\w*|лаб\w*|семинар\w*|зач[её]т|экзамен|консультац\w*)\b"""
    )
    private val monthNames = listOf(
        "январ", "феврал", "март", "апрел", "ма", "июн", "июл", "август",
        "сентябр", "октябр", "ноябр", "декабр"
    )

    // ============================================================ ПУБЛИЧНОЕ

    /** Автоопределение раскладки по первым строкам. */
    fun detectConfig(rows: List<List<String>>): ImportConfig {
        val clean = normalize(rows)

        // WEEKS: блоки «1 неделя» / «2 неделя» + шапка со «Время» и группами.
        val weekRegex = Regex("""\d\s*недел""", RegexOption.IGNORE_CASE)
        val hasWeekMarker = clean.any { row -> row.any { weekRegex.containsMatchIn(it) } }
        val weekHeader = clean.indexOfFirst { row ->
            row.any { it.trim().equals("Время", ignoreCase = true) } &&
                row.any { isGroupHeader(it) }
        }
        if (hasWeekMarker && weekHeader >= 0) {
            return ImportConfig(mode = Mode.WEEKS, headerRow = weekHeader)
        }

        // GRID: ищем строку с ≥2 днями/датами
        val dayRow = clean.indexOfFirst { row -> row.count { parseDayCell(it) != null } >= 2 }
        if (dayRow >= 0) {
            val dayColumns = clean[dayRow].indices.filter { parseDayCell(clean[dayRow][it]) != null }.toSet()
            val timeCol = findGridTimeColumn(clean, dayRow, dayColumns)
            return ImportConfig(mode = Mode.GRID, dayRow = dayRow, timeCol = timeCol ?: -1)
        }

        // ROWS: ищем столбец с ≥2 днями/датами (дни по строкам, время по столбцам)
        val maxCols = clean.maxOfOrNull { it.size } ?: 0
        var bestCol = -1
        var bestCount = 0
        for (c in 0 until maxCols) {
            val count = clean.count { it.getOrNull(c)?.let { v -> parseDayCell(v) != null } == true }
            if (count > bestCount) {
                bestCount = count
                bestCol = c
            }
        }
        if (bestCount >= 2 && bestCol >= 0) {
            val timeRow = findRowsTimeRow(clean, bestCol)
            return ImportConfig(mode = Mode.ROWS, dayCol = bestCol, timeRow = timeRow ?: -1)
        }

        // TABLE: ищем шапку
        val headerRow = clean.indexOfFirst { isHeader(it) }
        if (headerRow >= 0) {
            return ImportConfig(mode = Mode.TABLE, headerRow = headerRow, cols = mapColumns(clean[headerRow]))
        }
        return ImportConfig(mode = Mode.TABLE, headerRow = 0)
    }

    fun toLessons(rows: List<List<String>>, config: ImportConfig, defaultDay: Int): List<Lesson> {
        val clean = normalize(rows)
        if (clean.isEmpty()) return emptyList()
        return when (config.mode) {
            Mode.GRID -> parseGrid(clean, config)
            Mode.ROWS -> parseRows(clean, config)
            Mode.WEEKS -> parseWeeks(clean, config)
            Mode.TABLE -> parseTable(clean, config, defaultDay)
        }
    }

    /** Авто: определить раскладку и сразу разобрать. */
    fun toLessons(rows: List<List<String>>, defaultDay: Int): List<Lesson> {
        val clean = normalize(rows)
        if (clean.isEmpty()) return emptyList()
        val config = detectConfig(clean)
        val result = toLessons(clean, config, defaultDay)
        if (result.isNotEmpty()) return result
        // запасной путь — свободный текст
        val text = clean.joinToString("\n") { row -> row.filter { it.isNotEmpty() }.joinToString(" ") }
        return ScheduleParser.parse(text, defaultDay)
    }

    fun normalize(rows: List<List<String>>): List<List<String>> = rows
        .map { row -> row.map { it.replace('\u00A0', ' ').trim() } }
        .filter { row -> row.any { it.isNotEmpty() } }

    // ================================================================ GRID

    private fun parseGrid(rows: List<List<String>>, config: ImportConfig): List<Lesson> {
        val dayRowIndex = config.dayRow
        if (dayRowIndex < 0 || dayRowIndex >= rows.size) return emptyList()

        val dayColumns = mutableMapOf<Int, Int>()
        rows[dayRowIndex].forEachIndexed { index, value ->
            parseDayCell(value)?.let { dayColumns[index] = it }
        }
        if (dayColumns.isEmpty()) return emptyList()

        val timeCol = if (config.timeCol >= 0) config.timeCol else findGridTimeColumn(rows, dayRowIndex, dayColumns.keys)

        val lessons = mutableListOf<Lesson>()
        var lastStart = ""
        var lastEnd = ""
        var rowCounter = 0

        for (i in dayRowIndex + 1 until rows.size) {
            val row = rows[i]
            rowCounter++

            val timeCell = timeCol?.let { row.getOrNull(it).orEmpty() } ?: ""
            val time = resolveTime(timeCell, rowCounter)
            if (time != null) {
                lastStart = time.first
                lastEnd = time.second
            }

            val start = time?.first ?: lastStart
            val end = time?.second ?: lastEnd
            if (start.isBlank()) continue

            for ((column, day) in dayColumns) {
                val content = row.getOrNull(column).orEmpty()
                if (content.isBlank()) continue
                for (chunk in splitCell(content)) {
                    parseChunk(chunk, start, end, day)?.let { lessons += it }
                }
            }
        }
        return lessons
    }

    private fun findGridTimeColumn(rows: List<List<String>>, dayRow: Int, dayColumns: Set<Int>): Int? {
        for (r in maxOf(0, dayRow - 2)..dayRow) {
            val row = rows.getOrNull(r) ?: continue
            row.forEachIndexed { index, value ->
                val c = value.lowercase()
                if (index !in dayColumns &&
                    (c.contains("время") || c.contains("пара") || c.contains("начало"))
                ) return index
            }
        }
        val candidates = mutableSetOf<Int>()
        val leadingNumber = Regex("""^\s*\d{1,2}\b""")
        for (i in dayRow + 1 until minOf(rows.size, dayRow + 12)) {
            rows[i].forEachIndexed { index, value ->
                if (index !in dayColumns) {
                    val trimmed = value.trim()
                    val looksLikeTime = rangeRegex.containsMatchIn(value) ||
                        compactRangeRegex.containsMatchIn(value) ||
                        (trimmed.toIntOrNull() in 1..8) ||
                        (trimmed.length <= 12 && leadingNumber.containsMatchIn(trimmed))
                    if (looksLikeTime) candidates.add(index)
                }
            }
        }
        return candidates.minOrNull()
    }

    // =============================================================== ROWS

    /**
     * Дни по строкам (Пн, Вт, … в столбце [dayCol]), время по столбцам
     * (в строке [timeRow] либо в первой строке-шапке).
     */
    private fun parseRows(rows: List<List<String>>, config: ImportConfig): List<Lesson> {
        val dayCol = config.dayCol
        if (dayCol < 0) return emptyList()

        val timeRow = if (config.timeRow >= 0) config.timeRow else -1
        val maxCols = rows.maxOfOrNull { it.size } ?: 0

        // Столбцы со временем: из строки timeRow, иначе по заголовку
        val timeColumns = linkedMapOf<Int, Pair<String, String>>()
        if (timeRow >= 0 && timeRow < rows.size) {
            for (c in 0 until maxCols) {
                if (c == dayCol) continue
                val cell = rows[timeRow].getOrNull(c).orEmpty()
                val t = resolveTime(cell, c) ?: continue
                if (cell.isNotBlank()) timeColumns[c] = t
            }
        }
        if (timeColumns.isEmpty()) return emptyList()

        val lessons = mutableListOf<Lesson>()
        for (r in rows.indices) {
            val dayCell = rows[r].getOrNull(dayCol).orEmpty()
            val day = parseDayCell(dayCell) ?: continue
            for ((c, time) in timeColumns) {
                val content = rows[r].getOrNull(c).orEmpty()
                if (content.isBlank()) continue
                for (chunk in splitCell(content)) {
                    parseChunk(chunk, time.first, time.second, day)?.let { lessons += it }
                }
            }
        }
        return lessons
    }

    private fun findRowsTimeRow(rows: List<List<String>>, dayCol: Int): Int? {
        // строка, где больше всего «времени» вне столбца дней
        var bestRow = -1
        var bestScore = 0
        val limit = minOf(rows.size, 8)
        for (r in 0 until limit) {
            var score = 0
            rows[r].forEachIndexed { c, v ->
                if (c != dayCol) {
                    val trimmed = v.trim()
                    if (rangeRegex.containsMatchIn(v) || compactRangeRegex.containsMatchIn(v) ||
                        singleTimeRegex.containsMatchIn(v) || trimmed.toIntOrNull() in 1..8
                    ) score++
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestRow = r
            }
        }
        return if (bestScore >= 2) bestRow else null
    }

    // =============================================================== TABLE

    private fun parseTable(rows: List<List<String>>, config: ImportConfig, defaultDay: Int): List<Lesson> {
        val cols = config.cols
        val headerIndex = config.headerRow.coerceIn(0, maxOf(0, rows.size - 1))
        val lessons = mutableListOf<Lesson>()
        var currentDay = defaultDay

        for (i in headerIndex + 1 until rows.size) {
            val row = rows[i]

            parseDayCell(cell(row, cols.day))?.let { currentDay = it }

            var start = ""
            var end = ""

            val timeCell = cell(row, cols.time)
            val range = rangeRegex.find(timeCell)
            if (range != null) {
                start = normalizeTime(range.groupValues[1])
                end = normalizeTime(range.groupValues[2])
            } else {
                val startCell = cell(row, cols.start)
                val endCell = cell(row, cols.end)
                val startFound = singleTimeRegex.find(startCell.ifBlank { timeCell })
                val endFound = singleTimeRegex.find(endCell)
                if (startFound != null) {
                    start = normalizeTime(startFound.groupValues[1])
                    end = if (endFound != null) normalizeTime(endFound.groupValues[1])
                    else TimeUtils.fromMinutes(TimeUtils.toMinutes(start) + 90)
                } else {
                    val num = (cell(row, cols.pair).ifBlank { timeCell }).trim().toIntOrNull()
                    if (num != null && num in 1..bellTimes.size) {
                        start = bellTimes[num - 1].first
                        end = bellTimes[num - 1].second
                    }
                }
            }

            if (start.isBlank()) {
                val found = rangeRegex.find(row.joinToString(" "))
                if (found != null) {
                    start = normalizeTime(found.groupValues[1])
                    end = normalizeTime(found.groupValues[2])
                } else continue
            }

            var subject = cell(row, cols.subject)
            if (subject.isBlank()) {
                subject = row.filterIndexed { idx, value ->
                    value.isNotBlank() && idx != cols.day && idx != cols.time &&
                        idx != cols.pair && idx != cols.room && idx != cols.teacher &&
                        idx != cols.type && idx != cols.start && idx != cols.end
                }.maxByOrNull { it.length }.orEmpty()
            }

            val room = cell(row, cols.room)
            if (subject.isBlank() && room.isBlank()) continue

            lessons += Lesson(
                day = currentDay,
                start = start,
                end = end,
                subject = subject.ifBlank { "Пара" },
                room = room,
                teacher = cell(row, cols.teacher),
                type = normalizeType(cell(row, cols.type))
            )
        }
        return lessons
    }

    fun isHeader(row: List<String>): Boolean {
        val hits = row.count { cell ->
            val c = cell.lowercase()
            headerKeywords.any { c.contains(it) }
        }
        return hits >= 2
    }

    fun mapColumns(header: List<String>): Cols {
        fun find(vararg keys: String): Int? = header.indexOfFirst { cell ->
            val c = cell.lowercase()
            keys.any { c.contains(it) }
        }
        return Cols(
            day = find("день", "дням", "дата", "дн."),
            time = find("время", "часы", "расписан"),
            start = find("начало", "начал"),
            end = find("конец", "окончани"),
            pair = find("пара", "№ пар", "номер пар"),
            subject = find("предмет", "дисциплин", "наименование", "урок", "занятие"),
            room = find("аудитор", "кабинет", "каб.", "класс", "место"),
            teacher = find("преподав", "учител", "педагог", "фио"),
            type = find("тип", "вид", "форма")
        )
    }

    // =============================================================== WEEKS

    /**
     * Раскладка «2 недели × 2 группы»: блоки «1 неделя» / «2 неделя»,
     * день в столбце [dayCol], время в [timeCol], на каждую группу —
     * столбец предмета и следующий за ним столбец аудитории.
     * Лекция «на две группы» (merged) попадает в одну пару без привязки к группе.
     */
    private fun parseWeeks(rows: List<List<String>>, config: ImportConfig): List<Lesson> {
        val lessons = mutableListOf<Lesson>()
        var currentWeek = 1
        var currentDay = -1
        var dayCol = 0
        var timeCol = -1
        var groups: List<GroupCol> = emptyList()
        var inBlock = false

        for (i in rows.indices) {
            val row = rows[i]

            // маркер блока недели (цифра + «неделя»; не путать с «понедельник»)
            val marker = row.firstOrNull {
                Regex("""\d\s*недел""", RegexOption.IGNORE_CASE).containsMatchIn(it)
            }
            if (marker != null) {
                val num = Regex("""(\d)\s*недел""", RegexOption.IGNORE_CASE)
                    .find(marker)?.groupValues?.get(1)?.toIntOrNull()
                currentWeek = num ?: if (currentWeek == 1) 2 else 1
                currentDay = -1
                inBlock = false
                continue
            }

            // шапка блока
            val timeIndex = row.indexOfFirst { it.trim().equals("Время", ignoreCase = true) }
            if (timeIndex >= 0) {
                timeCol = timeIndex
                dayCol = row.indexOfFirst {
                    val c = it.trim().lowercase()
                    c == "д/н" || c == "день" || c == "дня" || c == "дни"
                }.takeIf { it >= 0 } ?: 0
                groups = detectGroups(row, timeCol)
                inBlock = groups.isNotEmpty()
                continue
            }

            if (!inBlock || timeCol < 0) continue

            parseDayCell(row.getOrNull(dayCol).orEmpty())?.let { currentDay = it }
            if (currentDay < 0) continue

            val time = parseExplicitRange(row.getOrNull(timeCol).orEmpty()) ?: continue

            val entries = groups.map { g ->
                RawEntry(
                    group = g.name,
                    subject = row.getOrNull(g.subjectCol).orEmpty().trim(),
                    room = row.getOrNull(g.roomCol).orEmpty().trim()
                )
            }.filter { it.subject.isNotBlank() }
            if (entries.isEmpty()) continue

            // Лекция на обе группы: одинаковый текст в нескольких группах.
            val combined = entries.groupBy { it.subject }.entries
                .firstOrNull { it.value.size >= 2 }?.key
            val combinedRoom = entries
                .map { if (it.room == it.subject) "" else it.room }
                .firstOrNull { it.isNotBlank() }.orEmpty()

            val addedCombined = mutableSetOf<String>()
            for (e in entries) {
                val parsed = parseSubjectCell(e.subject) ?: continue
                val isCombined = combined != null && e.subject == combined
                var room = if (e.room == e.subject) "" else e.room
                if (isCombined && room.isBlank()) room = combinedRoom
                if (isCombined && addedCombined.contains(e.subject)) continue
                if (isCombined) addedCombined.add(e.subject)
                lessons += Lesson(
                    day = currentDay,
                    week = currentWeek,
                    group = if (isCombined) "" else e.group,
                    start = time.first,
                    end = time.second,
                    subject = parsed.first,
                    room = room,
                    teacher = parsed.second,
                    type = parsed.third
                )
            }
        }
        return lessons
    }

    private data class GroupCol(val name: String, val subjectCol: Int, val roomCol: Int)
    private data class RawEntry(val group: String, val subject: String, val room: String)

    private fun detectGroups(header: List<String>, timeCol: Int): List<GroupCol> {
        val result = mutableListOf<GroupCol>()
        var c = timeCol + 1
        while (c < header.size) {
            val cell = header[c].trim()
            val lower = cell.lowercase()
            val isRoom = lower.contains("ауд")
            val isNoise = cell.isBlank() || isRoom || lower == "№" || lower == "п/п" || cell.toIntOrNull() != null
            if (!isNoise) {
                val nextLower = header.getOrNull(c + 1)?.trim()?.lowercase().orEmpty()
                val roomCol = if (nextLower.contains("ауд")) c + 1 else -1
                result += GroupCol(name = cell, subjectCol = c, roomCol = roomCol)
                c += if (roomCol >= 0) 2 else 1
            } else {
                c++
            }
        }
        return result
    }

    private fun isGroupHeader(cell: String): Boolean {
        val c = cell.trim()
        if (c.isBlank()) return false
        val lower = c.lowercase()
        if (lower.contains("ауд") || lower == "№" || lower == "п/п") return false
        return Regex("""[А-ЯЁA-Z]{2,}[- ]?\d{1,4}""").containsMatchIn(c) || lower.contains("групп")
    }

    /**
     * «ОДБ.01 Русский язык (пз), Лисовенко В.В., педагогический работник»
     *  → (Русский язык, Лисовенко В.В., Практика)
     */
    private fun parseSubjectCell(raw: String): Triple<String, String, String>? {
        var text = raw.replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim()
        if (text.isBlank()) return null
        if (text.contains("самостоятельной работы", ignoreCase = true)) return null

        var type = ""
        Regex("""\(([^)]*)\)""").find(text)?.let {
            type = normalizeType(it.groupValues[1])
            text = text.removeRange(it.range).trim()
        }

        val parts = text.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        var subject = parts.firstOrNull().orEmpty()
        var teacher = ""
        if (parts.size >= 2) {
            val candidate = parts[1]
            val lc = candidate.lowercase()
            if (!lc.contains("преподаватель") && !lc.contains("работник")) teacher = candidate
        }

        subject = subject.replace(Regex("""^[А-ЯЁA-Z]{2,5}\.?\s*\d{1,2}\s+"""), "").trim()
        if (subject.isBlank()) return null
        return Triple(subject, teacher, type)
    }

    /** «8:00-9:30», «09:40–11:10» → пара нормализованного времени. */
    private fun parseExplicitRange(cell: String): Pair<String, String>? {
        if (cell.isBlank()) return null
        rangeRegex.find(cell)?.let {
            return normalizeTime(it.groupValues[1]) to normalizeTime(it.groupValues[2])
        }
        compactRangeRegex.find(cell)?.let { m ->
            val a = compactToTime(m.groupValues[1])
            val b = compactToTime(m.groupValues[2])
            if (a != null && b != null) return a to b
        }
        return null
    }

    /**
     * Опорная дата 1-й недели из шапки файла: диапазон «07.12-19.12.26».
     * Возвращает понедельник (мс) недели, с которой начинается расписание.
     */
    fun findWeekAnchor(rows: List<List<String>>): Long? {
        val re = Regex("""(\d{1,2})\.(\d{1,2})\s*[-–—]\s*(\d{1,2})\.(\d{1,2})(?:\.(\d{2,4}))?""")
        for (row in rows) {
            for (cell in row) {
                val m = re.find(cell) ?: continue
                val d = m.groupValues[1].toIntOrNull() ?: continue
                val mo = m.groupValues[2].toIntOrNull() ?: continue
                var y = m.groupValues[5].toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
                if (y in 1..99) y += 2000
                val cal = Calendar.getInstance()
                cal.isLenient = false
                cal.set(y, mo - 1, d, 0, 0, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val dow = cal.get(Calendar.DAY_OF_WEEK)
                val shift = if (dow == Calendar.SUNDAY) 6 else dow - 2
                cal.add(Calendar.DAY_OF_YEAR, -shift)
                return cal.timeInMillis
            }
        }
        return null
    }

    // ================================================================ ЯЧЕЙКИ

    private fun splitCell(content: String): List<String> {
        val byBlank = content.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (byBlank.size > 1) return byBlank
        val lines = content.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        val buffer = StringBuilder()
        for (line in lines) {
            if (rangeRegex.containsMatchIn(line) && buffer.isNotEmpty()) {
                result += buffer.toString().trim()
                buffer.setLength(0)
            }
            if (buffer.isNotEmpty()) buffer.append('\n')
            buffer.append(line)
        }
        if (buffer.isNotEmpty()) result += buffer.toString().trim()
        return result
    }

    private fun parseChunk(chunk: String, start: String, end: String, day: Int): Lesson? {
        var text = chunk

        var localStart = start
        var localEnd = end
        rangeRegex.find(text)?.let {
            localStart = normalizeTime(it.groupValues[1])
            localEnd = normalizeTime(it.groupValues[2])
            text = text.removeRange(it.range)
        } ?: compactRangeRegex.find(text)?.let { m ->
            val a = compactToTime(m.groupValues[1])
            val b = compactToTime(m.groupValues[2])
            if (a != null && b != null) {
                localStart = a
                localEnd = b
                text = text.removeRange(m.range)
            }
        }

        var room = ""
        roomRegex.find(text)?.let {
            room = it.groupValues[1].trim()
            text = text.removeRange(it.range)
        }

        var teacher = ""
        teacherRegex.find(text)?.let {
            teacher = it.value.trim()
            text = text.removeRange(it.range)
        }

        var type = ""
        typeRegex.find(text)?.let {
            type = normalizeType(it.value)
            text = text.removeRange(it.range)
        }

        val parts = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (room.isEmpty()) {
            parts.firstOrNull { bareRoomRegex.matches(it) }?.let {
                room = it
                text = text.replaceFirst(it, "")
            }
        }

        val subject = text.lines()
            .map { it.trim().trim(',', '-', '–', '—', ':', ';') }
            .filter { it.isNotEmpty() && it != room && it != teacher }
            .joinToString(" ")
            .trim()

        if (subject.isBlank() && room.isBlank()) return null

        return Lesson(
            day = day,
            start = localStart,
            end = localEnd,
            subject = subject.ifBlank { "Пара" },
            room = room,
            teacher = teacher,
            type = type
        )
    }

    private fun resolveTime(cell: String, rowIndex: Int): Pair<String, String>? {
        if (cell.isBlank()) return null
        rangeRegex.find(cell)?.let {
            return normalizeTime(it.groupValues[1]) to normalizeTime(it.groupValues[2])
        }
        compactRangeRegex.find(cell)?.let { m ->
            val a = compactToTime(m.groupValues[1])
            val b = compactToTime(m.groupValues[2])
            if (a != null && b != null) return a to b
        }
        val single = singleTimeRegex.find(cell)
        if (single != null) {
            val start = normalizeTime(single.groupValues[1])
            return start to TimeUtils.fromMinutes(TimeUtils.toMinutes(start) + 90)
        }
        val num = cell.trim().toIntOrNull()
        if (num != null && num in 1..bellTimes.size) return bellTimes[num - 1]
        Regex("""^\s*(\d{1,2})""").find(cell)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            if (n != null && n in 1..bellTimes.size) return bellTimes[n - 1]
        }
        val idx = (rowIndex - 1).coerceIn(0, bellTimes.size - 1)
        return bellTimes[idx]
    }

    /** «830» → «08:30», «1430» → «14:30». */
    private fun compactToTime(raw: String): String? {
        val s = raw.trim()
        if (s.length == 3) {
            val h = s.substring(0, 1).toIntOrNull() ?: return null
            val m = s.substring(1).toIntOrNull() ?: return null
            if (h in 0..23 && m in 0..59) return "%02d:%02d".format(h, m)
        }
        if (s.length == 4) {
            val h = s.substring(0, 2).toIntOrNull() ?: return null
            val m = s.substring(2).toIntOrNull() ?: return null
            if (h in 0..23 && m in 0..59) return "%02d:%02d".format(h, m)
        }
        return null
    }

    private fun normalizeTime(value: String): String =
        TimeUtils.fromMinutes(TimeUtils.toMinutes(value))

    fun normalizeType(raw: String): String {
        val l = raw.trim().lowercase()
        if (l.isBlank()) return ""
        return when {
            l.startsWith("лекц") || l == "лек" -> "Лекция"
            l == "пз" || l.startsWith("практ") -> "Практика"
            l.startsWith("лаб") -> "Лабораторная"
            l.startsWith("сем") -> "Семинар"
            l.startsWith("зач") -> "Зачёт"
            l.startsWith("экзам") -> "Экзамен"
            l.startsWith("консульт") -> "Консультация"
            else -> raw.trim().replaceFirstChar { it.uppercase() }
        }
    }

    private fun cell(row: List<String>, index: Int?): String =
        index?.let { row.getOrNull(it).orEmpty() } ?: ""

    // ============================================================== ДАТЫ

    /** «Пн», «Понедельник», «02.09», «2 сентября» → 1..7 (или null). */
    fun parseDayCell(cell: String): Int? {
        if (cell.isBlank()) return null
        TimeUtils.parseDay(cell)?.let { return it }

        dateRegex.find(cell)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@let
            val mo = m.groupValues[2].toIntOrNull() ?: return@let
            var y = m.groupValues[3].toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
            if (y in 1..99) y += 2000
            if (d in 1..31 && mo in 1..12) return weekdayOf(y, mo, d)
        }

        val lower = cell.lowercase()
        val dayNumber = Regex("""(\d{1,2})""").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        if (dayNumber != null && dayNumber in 1..31) {
            val monthIndex = monthNames.indexOfFirst { lower.contains(it) }
            if (monthIndex >= 0) {
                return weekdayOf(Calendar.getInstance().get(Calendar.YEAR), monthIndex + 1, dayNumber)
            }
        }
        return null
    }

    private fun weekdayOf(year: Int, month: Int, day: Int): Int? = runCatching {
        val cal = Calendar.getInstance()
        cal.isLenient = false
        cal.set(year, month - 1, day)
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SUNDAY) 7 else dow - 1
    }.getOrNull()
}
