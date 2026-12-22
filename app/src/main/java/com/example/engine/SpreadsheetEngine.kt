package com.example.engine

import android.util.Xml
import com.example.model.ParsedSpreadsheet
import com.example.model.SpreadsheetSheet
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.math.pow

/**
 * Pure-Kotlin reader for .xlsx (OOXML), legacy .xls (BIFF8 in OLE2), and .csv/.tsv spreadsheets.
 */
object SpreadsheetEngine {

    fun read(bytes: ByteArray, extension: String): ParsedSpreadsheet {
        if (bytes.isEmpty()) {
            return ParsedSpreadsheet(
                sheets = listOf(SpreadsheetSheet("Sheet1", emptyList(), 0)),
                sourceFormat = extension.uppercase()
            )
        }
        return when {
            DocxEngine.isZip(bytes) -> readXlsx(bytes)
            CfbfReader.isCfbf(bytes) -> readXlsBiff8(bytes)
            extension.equals("tsv", true) -> readDelimited(bytes, '\t', "TSV")
            else -> readDelimited(bytes, ',', "CSV")
        }
    }

    private fun readXlsx(bytes: ByteArray): ParsedSpreadsheet {
        val entries = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name.lowercase()] = zis.readBytes()
                }
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedstrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val relsMap = entries["xl/_rels/workbook.xml.rels"]?.let { parseRels(it) } ?: emptyMap()
        val sheetInfos = entries["xl/workbook.xml"]?.let { parseWorkbookSheets(it) } ?: emptyList()

        val sheets = ArrayList<SpreadsheetSheet>()
        if (sheetInfos.isNotEmpty()) {
            sheetInfos.forEachIndexed { idx, (name, rId) ->
                val targetRaw = relsMap[rId] ?: "worksheets/sheet${idx + 1}.xml"
                val normalized = if (targetRaw.startsWith("/")) {
                    targetRaw.trimStart('/').lowercase()
                } else if (targetRaw.startsWith("xl/", true)) {
                    targetRaw.lowercase()
                } else {
                    "xl/${targetRaw.lowercase()}"
                }
                val sheetBytes = entries[normalized] ?: return@forEachIndexed
                sheets.add(parseWorksheetXml(name, sheetBytes, sharedStrings))
            }
        }
        // Fallback if workbook.xml wasn't linked cleanly
        if (sheets.isEmpty()) {
            entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                .sorted()
                .forEachIndexed { idx, path ->
                    sheets.add(parseWorksheetXml("Trang ${idx + 1}", entries[path]!!, sharedStrings))
                }
        }
        return ParsedSpreadsheet(
            sheets = if (sheets.isEmpty()) listOf(SpreadsheetSheet("Sheet1", emptyList(), 0)) else sheets,
            sourceFormat = "XLSX"
        )
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val list = ArrayList<String>()
        var inSi = false
        var inT = false
        val buf = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> { inSi = true; buf.setLength(0) }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> if (inT) buf.append(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
                        "si" -> { list.add(buf.toString()); inSi = false }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseRels(xmlBytes: ByteArray): Map<String, String> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val map = HashMap<String, String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name?.endsWith("Relationship") == true) {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (id != null && target != null) map[id] = target
            }
            event = parser.next()
        }
        return map
    }

    private fun parseWorkbookSheets(xmlBytes: ByteArray): List<Pair<String, String>> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val list = ArrayList<Pair<String, String>>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                var name = "Sheet"
                var rId = ""
                for (i in 0 until parser.attributeCount) {
                    val attr = parser.getAttributeName(i)
                    if (attr == "name") name = parser.getAttributeValue(i)
                    if (attr == "id") rId = parser.getAttributeValue(i)
                }
                list.add(name to rId)
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(sheetName: String, xmlBytes: ByteArray, sharedStrings: List<String>): SpreadsheetSheet {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        val rowMap = LinkedHashMap<Int, MutableMap<Int, String>>()
        var maxRow = 0
        var maxCol = 0

        var currentRow = -1
        var currentCol = -1
        var currentType: String? = null
        var inV = false
        var inT = false
        val valueBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "row" -> {
                        val r = (0 until parser.attributeCount)
                            .firstOrNull { parser.getAttributeName(it) == "r" }
                            ?.let { parser.getAttributeValue(it).toIntOrNull() }
                        currentRow = (r ?: (maxRow + 1)) - 1
                        if (currentRow > maxRow) maxRow = currentRow
                        rowMap.getOrPut(currentRow) { HashMap() }
                    }
                    "c" -> {
                        currentType = null
                        var ref = ""
                        for (i in 0 until parser.attributeCount) {
                            when (parser.getAttributeName(i)) {
                                "r" -> ref = parser.getAttributeValue(i)
                                "t" -> currentType = parser.getAttributeValue(i)
                            }
                        }
                        val (rowIdx, colIdx) = parseCellRef(ref)
                        if (rowIdx >= 0) {
                            currentRow = rowIdx
                            if (rowIdx > maxRow) maxRow = rowIdx
                        }
                        currentCol = colIdx.takeIf { it >= 0 } ?: (currentCol + 1)
                        if (currentCol > maxCol) maxCol = currentCol
                        valueBuf.setLength(0)
                    }
                    "v" -> { inV = true; valueBuf.setLength(0) }
                    "t" -> { inT = true }
                }
                XmlPullParser.TEXT -> {
                    if (inV || inT) valueBuf.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> {
                        val raw = valueBuf.toString()
                        val display = when (currentType) {
                            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            "inlineStr", "str" -> raw
                            else -> formatNumeric(raw)
                        }
                        if (currentRow >= 0 && currentCol >= 0) {
                            rowMap.getOrPut(currentRow) { HashMap() }[currentCol] = display
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (rowMap.isEmpty()) return SpreadsheetSheet(sheetName, emptyList(), 0)
        val totalRows = (maxRow + 1).coerceAtMost(500)
        val totalCols = (maxCol + 1).coerceAtMost(40)
        val grid = (0 until totalRows).map { r ->
            val map = rowMap[r]
            (0 until totalCols).map { c -> map?.get(c) ?: "" }
        }.dropLastWhile { row -> row.all { it.isBlank() } }

        return SpreadsheetSheet(sheetName, grid, totalCols)
    }

    private fun parseCellRef(ref: String): Pair<Int, Int> {
        if (ref.isEmpty()) return -1 to -1
        var col = 0
        var i = 0
        while (i < ref.length && ref[i].isLetter()) {
            col = col * 26 + (ref[i].uppercaseChar() - 'A' + 1)
            i++
        }
        val row = ref.substring(i).toIntOrNull() ?: 0
        return (row - 1) to (col - 1)
    }

    /**
     * Pure-Kotlin BIFF8 (.xls) parser reading BOUNDSHEET, SST (+CONTINUE), LABELSST, LABEL,
     * NUMBER, RK, MULRK, and cached FORMULA records from OLE2 Workbook/Book stream.
     */
    private fun readXlsBiff8(bytes: ByteArray): ParsedSpreadsheet {
        return try {
            val cfbf = CfbfReader(bytes)
            val stream = cfbf.getStream("Workbook") ?: cfbf.getStream("Book")
                ?: return ParsedSpreadsheet(emptyList(), "XLS (Binary)")
            val buf = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN)

            val sheetNames = ArrayList<String>()
            val sstChunks = ArrayList<ByteArray>()
            var lastRecWasSst = false
            val sheetsGrid = ArrayList<MutableMap<Pair<Int, Int>, String>>()
            var currentSheetIdx = -1

            var pos = 0
            while (pos + 4 <= stream.size) {
                val recType = buf.getShort(pos).toInt() and 0xFFFF
                val recLen = buf.getShort(pos + 2).toInt() and 0xFFFF
                val bodyStart = pos + 4
                if (bodyStart + recLen > stream.size) break

                when (recType) {
                    0x00FC -> { // SST
                        sstChunks.add(stream.copyOfRange(bodyStart, bodyStart + recLen))
                        lastRecWasSst = true
                    }
                    0x003C -> { // CONTINUE
                        if (lastRecWasSst) sstChunks.add(stream.copyOfRange(bodyStart, bodyStart + recLen))
                    }
                    else -> lastRecWasSst = false
                }

                if (recType == 0x0085 && recLen >= 8) { // BOUNDSHEET
                    val cch = stream[bodyStart + 6].toInt() and 0xFF
                    val grbit = stream[bodyStart + 7].toInt() and 0xFF
                    val isUtf16 = (grbit and 0x01) != 0
                    val nameLen = if (isUtf16) cch * 2 else cch
                    if (bodyStart + 8 + nameLen <= stream.size) {
                        val name = if (isUtf16) {
                            String(stream, bodyStart + 8, nameLen, Charsets.UTF_16LE)
                        } else {
                            String(stream, bodyStart + 8, nameLen, Charsets.ISO_8859_1)
                        }
                        sheetNames.add(name)
                    }
                }
                pos = bodyStart + recLen
            }

            val sst = parseBiff8Sst(sstChunks)

            // Second pass: read cell records per worksheet BOF
            pos = 0
            while (pos + 4 <= stream.size) {
                val recType = buf.getShort(pos).toInt() and 0xFFFF
                val recLen = buf.getShort(pos + 2).toInt() and 0xFFFF
                val bodyStart = pos + 4
                if (bodyStart + recLen > stream.size) break

                when (recType) {
                    0x0809 -> { // BOF
                        if (recLen >= 4) {
                            val subType = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                            if (subType == 0x0010) { // Worksheet
                                sheetsGrid.add(HashMap())
                                currentSheetIdx = sheetsGrid.lastIndex
                            }
                        }
                    }
                    0x00FD -> if (currentSheetIdx >= 0 && recLen >= 10) { // LABELSST
                        val row = buf.getShort(bodyStart).toInt() and 0xFFFF
                        val col = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                        val sstIdx = buf.getInt(bodyStart + 6)
                        if (sstIdx in sst.indices) {
                            sheetsGrid[currentSheetIdx][row to col] = sst[sstIdx]
                        }
                    }
                    0x0204 -> if (currentSheetIdx >= 0 && recLen >= 9) { // LABEL
                        val row = buf.getShort(bodyStart).toInt() and 0xFFFF
                        val col = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                        val cch = buf.getShort(bodyStart + 6).toInt() and 0xFFFF
                        val isUtf16 = (stream[bodyStart + 8].toInt() and 0x01) != 0
                        val byteLen = if (isUtf16) cch * 2 else cch
                        if (bodyStart + 9 + byteLen <= stream.size) {
                            val s = if (isUtf16) String(stream, bodyStart + 9, byteLen, Charsets.UTF_16LE)
                            else String(stream, bodyStart + 9, byteLen, Charsets.ISO_8859_1)
                            sheetsGrid[currentSheetIdx][row to col] = s
                        }
                    }
                    0x0203 -> if (currentSheetIdx >= 0 && recLen >= 14) { // NUMBER
                        val row = buf.getShort(bodyStart).toInt() and 0xFFFF
                        val col = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                        val num = buf.getDouble(bodyStart + 6)
                        sheetsGrid[currentSheetIdx][row to col] = formatDouble(num)
                    }
                    0x027E -> if (currentSheetIdx >= 0 && recLen >= 10) { // RK
                        val row = buf.getShort(bodyStart).toInt() and 0xFFFF
                        val col = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                        val rk = buf.getInt(bodyStart + 6)
                        sheetsGrid[currentSheetIdx][row to col] = formatDouble(decodeRk(rk))
                    }
                    0x00BD -> if (currentSheetIdx >= 0 && recLen >= 6) { // MULRK
                        val row = buf.getShort(bodyStart).toInt() and 0xFFFF
                        val firstCol = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                        val lastCol = buf.getShort(bodyStart + recLen - 2).toInt() and 0xFFFF
                        var offset = bodyStart + 4
                        for (col in firstCol..lastCol) {
                            if (offset + 6 > bodyStart + recLen - 2) break
                            val rk = buf.getInt(offset + 2)
                            sheetsGrid[currentSheetIdx][row to col] = formatDouble(decodeRk(rk))
                            offset += 6
                        }
                    }
                    0x0006 -> if (currentSheetIdx >= 0 && recLen >= 14) { // FORMULA cached numeric
                        val row = buf.getShort(bodyStart).toInt() and 0xFFFF
                        val col = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                        val marker = (buf.getShort(bodyStart + 12).toInt() and 0xFFFF)
                        if (marker != 0xFFFF) {
                            val num = buf.getDouble(bodyStart + 6)
                            sheetsGrid[currentSheetIdx][row to col] = formatDouble(num)
                        }
                    }
                }
                pos = bodyStart + recLen
            }

            val parsedSheets = sheetsGrid.mapIndexed { idx, map ->
                val name = sheetNames.getOrElse(idx) { "Trang ${idx + 1}" }
                if (map.isEmpty()) return@mapIndexed SpreadsheetSheet(name, emptyList(), 0)
                val maxR = (map.keys.maxOf { it.first } + 1).coerceAtMost(500)
                val maxC = (map.keys.maxOf { it.second } + 1).coerceAtMost(40)
                val rows = (0 until maxR).map { r -> (0 until maxC).map { c -> map[r to c] ?: "" } }
                SpreadsheetSheet(name, rows, maxC)
            }
            ParsedSpreadsheet(
                sheets = if (parsedSheets.isEmpty()) listOf(SpreadsheetSheet("Sheet1", emptyList(), 0)) else parsedSheets,
                sourceFormat = "XLS (BIFF8)"
            )
        } catch (_: Exception) {
            ParsedSpreadsheet(emptyList(), "XLS (Binary)")
        }
    }

    private fun parseBiff8Sst(chunks: List<ByteArray>): List<String> {
        if (chunks.isEmpty()) return emptyList()
        val first = chunks[0]
        if (first.size < 8) return emptyList()
        val uniqueCount = ByteBuffer.wrap(first, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(0, 100_000)

        var chunkIdx = 0
        var off = 8

        fun ensureByte(): Boolean {
            while (chunkIdx < chunks.size && off >= chunks[chunkIdx].size) {
                chunkIdx++
                off = 0
            }
            return chunkIdx < chunks.size
        }

        fun readByte(): Int {
            if (!ensureByte()) return 0
            return chunks[chunkIdx][off++].toInt() and 0xFF
        }

        fun readShort(): Int {
            val lo = readByte()
            val hi = readByte()
            return (hi shl 8) or lo
        }

        fun readInt(): Int {
            val b0 = readByte()
            val b1 = readByte()
            val b2 = readByte()
            val b3 = readByte()
            return (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
        }

        val result = ArrayList<String>(uniqueCount)
        for (i in 0 until uniqueCount) {
            if (!ensureByte()) break
            var charsLeft = readShort()
            var flags = readByte()
            var isUtf16 = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0
            val rtRuns = if (hasRich) readShort() else 0
            val extSize = if (hasExt) readInt() else 0

            val sb = StringBuilder(charsLeft)
            while (charsLeft > 0) {
                if (!ensureByte()) break
                if (off == 0 && chunkIdx > 0) {
                    // At CONTINUE boundary, first byte gives compression flag for remaining string
                    val contFlag = readByte()
                    isUtf16 = (contFlag and 0x01) != 0
                }
                val bytesAvail = chunks[chunkIdx].size - off
                val charStep = if (isUtf16) 2 else 1
                val charsCanRead = (bytesAvail / charStep).coerceAtMost(charsLeft)
                if (charsCanRead <= 0) {
                    chunkIdx++; off = 0; continue
                }
                val byteLen = charsCanRead * charStep
                if (isUtf16) {
                    sb.append(String(chunks[chunkIdx], off, byteLen, Charsets.UTF_16LE))
                } else {
                    sb.append(String(chunks[chunkIdx], off, byteLen, Charsets.ISO_8859_1))
                }
                off += byteLen
                charsLeft -= charsCanRead
            }
            // Skip rich-text formatting runs + phonetic extension
            var skip = rtRuns * 4 + extSize
            while (skip > 0 && ensureByte()) {
                val step = (chunks[chunkIdx].size - off).coerceAtMost(skip)
                off += step
                skip -= step
            }
            result.add(sb.toString())
        }
        return result
    }

    private fun decodeRk(rk: Int): Double {
        val div100 = (rk and 0x01) != 0
        val isInt = (rk and 0x02) != 0
        val value = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val bits = (rk and 0xFFFFFFFC.toInt()).toLong() shl 32
            java.lang.Double.longBitsToDouble(bits)
        }
        return if (div100) value / 100.0 else value
    }

    private fun readDelimited(bytes: ByteArray, delimiter: Char, format: String): ParsedSpreadsheet {
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        val lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n").filter { it.isNotEmpty() }
        val rows = lines.take(500).map { parseCsvLine(it, delimiter) }
        val maxCols = rows.maxOfOrNull { it.size } ?: 0
        return ParsedSpreadsheet(
            sheets = listOf(SpreadsheetSheet(format, rows.map { r -> r + List(maxCols - r.size) { "" } }, maxCols)),
            sourceFormat = format
        )
    }

    private fun parseCsvLine(line: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"'); i++
                    } else inQuotes = !inQuotes
                }
                c == delimiter && !inQuotes -> {
                    out.add(sb.toString().trim()); sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString().trim())
        return out
    }

    private fun formatNumeric(raw: String): String {
        val d = raw.toDoubleOrNull() ?: return raw
        return formatDouble(d)
    }

    private fun formatDouble(d: Double): String {
        if (d.isNaN() || d.isInfinite()) return ""
        return if (d == d.toLong().toDouble() && kotlin.math.abs(d) < 10.0.pow(12.0)) {
            d.toLong().toString()
        } else {
            java.lang.String.format(java.util.Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')
        }
    }

    fun columnLabel(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A' + rem))
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }
}
