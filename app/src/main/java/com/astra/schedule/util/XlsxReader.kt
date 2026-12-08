package com.astra.schedule.util

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TreeMap
import java.util.zip.ZipFile

/**
 * Минимальный читатель .xlsx без внешних библиотек.
 * .xlsx — это zip-архив с XML: читаем общие строки (sharedStrings.xml)
 * и листы (worksheets/sheetN.xml), возвращая строки/ячейки как текст.
 *
 * Объединённые ячейки (<mergeCell>) раскрываются: значение верхней левой
 * ячейки копируется во все ячейки диапазона. Это важно для расписаний,
 * где день недели и лекция «на две группы» занимают несколько ячеек.
 */
object XlsxReader {

    private data class MergeRange(val r1: Int, val c1: Int, val r2: Int, val c2: Int)

    /** Имена листов в порядке файла. */
    fun sheetNames(file: File): List<String> {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("xl/workbook.xml") ?: return emptyList()
            val names = mutableListOf<String>()
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, null)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                        parser.getAttributeValue(null, "name")?.let { names.add(it) }
                    }
                    event = parser.next()
                }
            }
            return names
        }
    }

    fun readRows(file: File, sheetName: String? = null): List<List<String>> {
        ZipFile(file).use { zip ->
            val shared = readSharedStrings(zip)
            val sheetPath = resolveSheetPath(zip, sheetName)
                ?: zip.entries().asSequence()
                    .firstOrNull { it.name.startsWith("xl/worksheets/") && it.name.endsWith(".xml") }
                    ?.name
                ?: throw IllegalArgumentException("В файле не найден лист Excel")
            zip.getInputStream(zip.getEntry(sheetPath)).use { return readSheet(it, shared) }
        }
    }

    // ------------------------------------------------------------ shared strings

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val result = mutableListOf<String>()
        zip.getInputStream(entry).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, null)
            var inSi = false
            val sb = StringBuilder()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "si" -> {
                            inSi = true
                            sb.setLength(0)
                        }
                        "t" -> if (inSi) sb.append(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "si" && inSi) {
                        result.add(sb.toString())
                        inSi = false
                    }
                }
                event = parser.next()
            }
        }
        return result
    }

    // ------------------------------------------------------------ sheet

    private fun readSheet(input: InputStream, shared: List<String>): List<List<String>> {
        val rowsByNum = TreeMap<Int, MutableList<String>>()
        val merges = mutableListOf<MergeRange>()

        val parser = Xml.newPullParser()
        parser.setInput(input, null)

        var currentRow: MutableList<String>? = null
        var currentRowNum = 0
        var inCell = false
        var colIndex = -1
        var cellType = "n"
        var cellValue: StringBuilder? = null
        var inlineText: StringBuilder? = null
        var inValue = false
        var inInlineT = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        currentRow = mutableListOf()
                        currentRowNum = parser.getAttributeValue(null, "r")?.toIntOrNull()
                            ?: (currentRowNum + 1)
                    }
                    "c" -> {
                        inCell = true
                        colIndex = columnIndex(parser.getAttributeValue(null, "r"))
                        cellType = parser.getAttributeValue(null, "t") ?: "n"
                        cellValue = StringBuilder()
                        inlineText = StringBuilder()
                    }
                    "v" -> if (inCell) inValue = true
                    "t" -> if (inCell && cellType == "inlineStr") inInlineT = true
                    "mergeCell" -> parser.getAttributeValue(null, "ref")
                        ?.let { ref -> parseRange(ref)?.let { merges.add(it) } }
                }

                XmlPullParser.TEXT -> {
                    if (inValue) cellValue?.append(parser.text)
                    if (inInlineT) inlineText?.append(parser.text)
                }

                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inValue = false
                    "t" -> inInlineT = false
                    "c" -> {
                        inCell = false
                        val raw = when (cellType) {
                            "inlineStr" -> inlineText?.toString().orEmpty()
                            else -> cellValue?.toString().orEmpty()
                        }
                        val value = resolveCell(cellType, raw, shared)
                        val row = currentRow
                        if (row != null && colIndex >= 0) {
                            while (row.size <= colIndex) row.add("")
                            row[colIndex] = value
                        }
                    }
                    "row" -> {
                        currentRow?.let { rowsByNum[currentRowNum] = it }
                        currentRow = null
                    }
                }
            }
            event = parser.next()
        }

        expandMerges(rowsByNum, merges)

        val maxRow = rowsByNum.lastKey() ?: 0
        val maxCol = rowsByNum.values.maxOfOrNull { it.size } ?: 0
        return (1..maxRow).map { r ->
            val row = rowsByNum[r]
            (0 until maxCol).map { c -> row?.getOrNull(c).orEmpty() }
        }
    }

    private fun expandMerges(rows: TreeMap<Int, MutableList<String>>, merges: List<MergeRange>) {
        for (m in merges) {
            val value = rows[m.r1]?.getOrNull(m.c1).orEmpty()
            if (value.isEmpty()) continue
            for (r in m.r1..m.r2) {
                val row = rows.getOrPut(r) { mutableListOf() }
                for (c in m.c1..m.c2) {
                    while (row.size <= c) row.add("")
                    if (row[c].isEmpty()) row[c] = value
                }
            }
        }
    }

    private fun parseRange(ref: String): MergeRange? {
        val parts = ref.split(":")
        val a = parseCellRef(parts[0]) ?: return null
        val b = parseCellRef(parts.getOrElse(1) { parts[0] }) ?: return null
        return MergeRange(
            minOf(a.first, b.first), minOf(a.second, b.second),
            maxOf(a.first, b.first), maxOf(a.second, b.second)
        )
    }

    /** "B12" -> (row 12, col 1). */
    private fun parseCellRef(ref: String): Pair<Int, Int>? {
        val m = Regex("([A-Za-z]+)(\\d+)").find(ref.trim()) ?: return null
        val col = columnIndex(m.groupValues[1])
        val row = m.groupValues[2].toIntOrNull() ?: return null
        return row to col
    }

    private fun resolveCell(type: String, raw: String, shared: List<String>): String {
        return when (type) {
            "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
            "inlineStr" -> raw
            "str" -> raw
            "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
            "e" -> ""
            "d" -> raw
            else -> formatNumber(raw)
        }
    }

    /** Числа Excel: 0..1 — доля суток (время), большие — дата, целые — как есть. */
    private fun formatNumber(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val d = s.toDoubleOrNull() ?: return s
        return when {
            d == 0.0 -> "0"
            d > 0.0 && d < 1.0 -> {
                val totalMin = Math.round(d * 24 * 60).toInt()
                "%02d:%02d".format(totalMin / 60, totalMin % 60)
            }
            d >= 40000.0 && d < 80000.0 -> serialToDate(d)
            d == Math.floor(d) && Math.abs(d) < 1_000_000_000.0 -> d.toLong().toString()
            else -> s
        }
    }

    private fun serialToDate(d: Double): String {
        // 25569 — количество дней между 1899-12-30 (эпоха Excel) и 1970-01-01
        val millis = Math.round((d - 25569.0) * 86_400_000.0)
        return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(millis))
    }

    private fun columnIndex(ref: String?): Int {
        if (ref.isNullOrEmpty()) return -1
        var col = 0
        for (ch in ref) {
            when (ch) {
                in 'A'..'Z' -> col = col * 26 + (ch - 'A' + 1)
                in 'a'..'z' -> col = col * 26 + (ch - 'a' + 1)
                else -> break
            }
        }
        return col - 1
    }

    // ------------------------------------------------------------ workbook

    /** Путь к XML нужного листа (по имени) или первого листа. */
    private fun resolveSheetPath(zip: ZipFile, sheetName: String?): String? {
        val rels = readRelationships(zip) ?: return null
        val sheets = readWorkbookSheets(zip) ?: return null
        val chosen = if (sheetName == null) sheets.firstOrNull()
        else sheets.firstOrNull { it.first == sheetName } ?: sheets.firstOrNull()
        val relId = chosen?.second ?: return null
        val target = rels[relId] ?: return null
        return normalizeSheetPath(target)
    }

    /** [(имя листа, rId)] */
    private fun readWorkbookSheets(zip: ZipFile): List<Pair<String, String>>? {
        val workbook = zip.getEntry("xl/workbook.xml") ?: return null
        val result = mutableListOf<Pair<String, String>>()
        zip.getInputStream(workbook).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, null)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                    val name = parser.getAttributeValue(null, "name") ?: ""
                    val id = parser.getAttributeValue(
                        "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id"
                    ) ?: parser.getAttributeValue(null, "r:id")
                    if (!id.isNullOrEmpty()) result.add(name to id)
                }
                event = parser.next()
            }
        }
        return result
    }

    private fun readRelationships(zip: ZipFile): Map<String, String>? {
        val rels = zip.getEntry("xl/_rels/workbook.xml.rels") ?: return null
        val result = mutableMapOf<String, String>()
        zip.getInputStream(rels).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, null)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (id != null && target != null) result[id] = target
                }
                event = parser.next()
            }
        }
        return result
    }

    private fun normalizeSheetPath(target: String): String {
        val t = target.removePrefix("/")
        return if (t.startsWith("xl/")) t else "xl/$t"
    }
}
