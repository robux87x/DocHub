package com.example.engine

import android.util.Xml
import com.example.model.ParsedPresentation
import com.example.model.PresentationSlide
import com.example.model.SlideTable
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

/**
 * Pure-Kotlin reader for .pptx (OOXML slides, tables, embedded images, speaker notes)
 * and legacy binary .ppt (OLE2 PowerPoint Document text atoms).
 */
object PresentationEngine {

    fun read(bytes: ByteArray, extension: String): ParsedPresentation {
        if (bytes.isEmpty()) {
            return ParsedPresentation(emptyList(), extension.uppercase())
        }
        return when {
            DocxEngine.isZip(bytes) -> readPptx(bytes)
            CfbfReader.isCfbf(bytes) -> readPptBinary(bytes)
            else -> ParsedPresentation(emptyList(), extension.uppercase())
        }
    }

    private fun readPptx(bytes: ByteArray): ParsedPresentation {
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

        val slidePaths = entries.keys
            .filter { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
            .sortedBy {
                Regex("slide(\\d+)\\.xml").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 999
            }

        val slides = slidePaths.mapIndexed { idx, slidePath ->
            val slideNum = Regex("slide(\\d+)\\.xml").find(slidePath)?.groupValues?.get(1)?.toIntOrNull() ?: (idx + 1)
            val xmlBytes = entries[slidePath]!!
            val relsPath = "ppt/slides/_rels/slide$slideNum.xml.rels"
            val rels = entries[relsPath]?.let { parseRels(it) } ?: emptyMap()

            val (title, bodyLines, tables, imageRelIds) = parseSlideXml(xmlBytes)
            val images = imageRelIds.mapNotNull { rId ->
                val target = rels[rId] ?: return@mapNotNull null
                val cleanPath = target
                    .replace("../", "ppt/")
                    .trimStart('/')
                    .lowercase()
                entries[cleanPath]
            }

            // Look for linked speaker notes slide
            val notesTarget = rels.values.firstOrNull { it.contains("notesSlide", ignoreCase = true) }
            val notesText = notesTarget?.let { target ->
                val path = target.replace("../", "ppt/").trimStart('/').lowercase()
                entries[path]?.let { extractAllText(it) }
            } ?: ""

            PresentationSlide(
                index = idx + 1,
                title = title.ifBlank { "Slide ${idx + 1}" },
                bodyLines = bodyLines,
                tables = tables,
                imageBytes = images,
                notes = notesText
            )
        }
        return ParsedPresentation(slides = slides, sourceFormat = "PPTX")
    }

    private data class SlideParseResult(
        val title: String,
        val bodyLines: List<String>,
        val tables: List<SlideTable>,
        val imageRelIds: List<String>
    )

    private fun parseSlideXml(xmlBytes: ByteArray): SlideParseResult {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSp = false
        var isTitleShape = false
        var inTbl = false
        var inTr = false
        var inTc = false
        var inP = false
        var inT = false

        val pBuf = StringBuilder()
        val shapeLines = ArrayList<String>()
        var title = ""
        val bodyLines = ArrayList<String>()

        val tables = ArrayList<SlideTable>()
        val currentRows = ArrayList<List<String>>()
        val currentRow = ArrayList<String>()
        val cellBuf = StringBuilder()
        val imageRelIds = ArrayList<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "sp" -> {
                        inSp = true
                        isTitleShape = false
                        shapeLines.clear()
                    }
                    "ph" -> if (inSp) {
                        val phType = (0 until parser.attributeCount)
                            .firstOrNull { parser.getAttributeName(it) == "type" }
                            ?.let { parser.getAttributeValue(it)?.lowercase() }
                        if (phType == "title" || phType == "ctrtitle") isTitleShape = true
                    }
                    "tbl" -> { inTbl = true; currentRows.clear() }
                    "tr" -> if (inTbl) { inTr = true; currentRow.clear() }
                    "tc" -> if (inTr) { inTc = true; cellBuf.setLength(0) }
                    "p" -> { inP = true; pBuf.setLength(0) }
                    "t" -> if (inP) inT = true
                    "blip" -> {
                        for (i in 0 until parser.attributeCount) {
                            if (parser.getAttributeName(i) == "embed") {
                                imageRelIds.add(parser.getAttributeValue(i))
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> if (inT) pBuf.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inT = false
                    "p" -> if (inP) {
                        val txt = pBuf.toString().trim()
                        if (txt.isNotEmpty()) {
                            if (inTc) {
                                if (cellBuf.isNotEmpty()) cellBuf.append(" ")
                                cellBuf.append(txt)
                            } else if (inSp) {
                                shapeLines.add(txt)
                            }
                        }
                        inP = false
                    }
                    "sp" -> if (inSp) {
                        if (shapeLines.isNotEmpty()) {
                            if (isTitleShape && title.isBlank()) {
                                title = shapeLines.joinToString(" ")
                            } else {
                                if (title.isBlank() && shapeLines.size == 1 && shapeLines[0].length < 80) {
                                    title = shapeLines[0]
                                } else {
                                    bodyLines.addAll(shapeLines)
                                }
                            }
                        }
                        inSp = false
                    }
                    "tc" -> if (inTc) {
                        currentRow.add(cellBuf.toString().trim())
                        inTc = false
                    }
                    "tr" -> if (inTr) {
                        if (currentRow.isNotEmpty()) currentRows.add(currentRow.toList())
                        inTr = false
                    }
                    "tbl" -> if (inTbl) {
                        if (currentRows.isNotEmpty()) tables.add(SlideTable(currentRows.toList()))
                        inTbl = false
                    }
                }
            }
            event = parser.next()
        }
        return SlideParseResult(title, bodyLines, tables, imageRelIds)
    }

    private fun extractAllText(xmlBytes: ByteArray): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val lines = ArrayList<String>()
        var inT = false
        var inP = false
        val pBuf = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "p" -> { inP = true; pBuf.setLength(0) }
                    "t" -> if (inP) inT = true
                }
                XmlPullParser.TEXT -> if (inT) pBuf.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inT = false
                    "p" -> {
                        val s = pBuf.toString().trim()
                        if (s.isNotEmpty() && s.all { it.isDigit() }.not()) lines.add(s)
                        inP = false
                    }
                }
            }
            event = parser.next()
        }
        return lines.joinToString("\n")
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

    /**
     * Reads legacy binary .ppt (PowerPoint 97-2003) text atoms from OLE2 "PowerPoint Document" stream.
     */
    private fun readPptBinary(bytes: ByteArray): ParsedPresentation {
        return try {
            val cfbf = CfbfReader(bytes)
            val stream = cfbf.getStream("PowerPoint Document")
                ?: return ParsedPresentation(emptyList(), "PPT (Binary)")
            val buf = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN)
            val blocks = ArrayList<String>()

            fun walk(start: Int, end: Int, depth: Int) {
                if (depth > 8) return
                var pos = start
                while (pos + 8 <= end) {
                    val verInst = buf.getShort(pos).toInt() and 0xFFFF
                    val recVer = verInst and 0x000F
                    val recType = buf.getShort(pos + 2).toInt() and 0xFFFF
                    val recLen = buf.getInt(pos + 4)
                    val dataStart = pos + 8
                    if (recLen < 0 || dataStart + recLen > end) break

                    when {
                        recVer == 0x0F -> walk(dataStart, dataStart + recLen, depth + 1)
                        recType == 4000 -> { // TextCharsAtom (UTF-16LE)
                            val txt = String(stream, dataStart, recLen - (recLen % 2), Charsets.UTF_16LE)
                                .replace('\r', '\n').trim()
                            if (txt.isNotEmpty() && txt != "*") blocks.add(txt)
                        }
                        recType == 4008 -> { // TextBytesAtom (CP1252)
                            val txt = String(stream, dataStart, recLen, Charsets.ISO_8859_1)
                                .replace('\r', '\n').trim()
                            if (txt.isNotEmpty() && txt != "*") blocks.add(txt)
                        }
                    }
                    pos = dataStart + recLen
                }
            }
            walk(0, stream.size, 0)

            val slides = if (blocks.isEmpty()) {
                emptyList()
            } else {
                blocks.chunked(4).mapIndexed { idx, chunk ->
                    PresentationSlide(
                        index = idx + 1,
                        title = chunk.firstOrNull() ?: "Slide ${idx + 1}",
                        bodyLines = chunk.drop(1)
                    )
                }
            }
            ParsedPresentation(slides = slides, sourceFormat = "PPT (Binary)")
        } catch (_: Exception) {
            ParsedPresentation(emptyList(), "PPT (Binary)")
        }
    }
}
