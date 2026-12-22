package com.example.engine

import android.util.Xml
import com.example.model.DocAlign
import com.example.model.DocBlock
import com.example.model.DocRun
import com.example.model.ParsedWordDocument
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object DocxEngine {

    fun isZip(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
    }

    fun read(bytes: ByteArray): ParsedWordDocument {
        var documentXml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name.equals("word/document.xml", ignoreCase = true)) {
                    documentXml = zis.readBytes()
                    break
                }
                entry = zis.nextEntry
            }
        }
        val xmlBytes = documentXml
            ?: return ParsedWordDocument(
                blocks = listOf(DocBlock.Paragraph(1L, listOf(DocRun("")))),
                sourceFormat = "DOCX",
                warningMessage = "Không tìm thấy nội dung word/document.xml trong tệp."
            )
        val blocks = parseDocumentXml(xmlBytes)
        return ParsedWordDocument(
            blocks = if (blocks.isEmpty()) listOf(DocBlock.Paragraph(1L, listOf(DocRun("")))) else blocks,
            sourceFormat = "DOCX"
        )
    }

    private fun parseDocumentXml(xmlBytes: ByteArray): List<DocBlock> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        val blocks = ArrayList<DocBlock>()
        var nextId = 1L

        var inBody = false
        var tableDepth = 0
        var inTableRow = false
        var inTableCell = false
        val currentTableRows = ArrayList<List<String>>()
        val currentRowCells = ArrayList<String>()
        val currentCellText = StringBuilder()

        var inParagraph = false
        var inPPr = false
        var inRun = false
        var inRPr = false
        var inText = false

        var pHeading = 0
        var pBullet = false
        var pAlign = DocAlign.LEFT
        val pRuns = ArrayList<DocRun>()

        var rBold = false
        var rItalic = false
        var rUnderline = false
        var rColor: String? = null
        var rSizeSp: Float? = null
        val rText = StringBuilder()

        fun flushRun() {
            if (rText.isNotEmpty()) {
                pRuns.add(
                    DocRun(
                        text = rText.toString(),
                        bold = rBold,
                        italic = rItalic,
                        underline = rUnderline,
                        colorHex = rColor,
                        sizeSp = rSizeSp
                    )
                )
                rText.setLength(0)
            }
        }

        fun attrVal(name: String): String? {
            for (i in 0 until parser.attributeCount) {
                if (parser.getAttributeName(i) == name) return parser.getAttributeValue(i)
            }
            return null
        }

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name ?: ""
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "body" -> inBody = true
                        "tbl" -> if (inBody) {
                            tableDepth++
                            if (tableDepth == 1) currentTableRows.clear()
                        }
                        "tr" -> if (tableDepth == 1) {
                            inTableRow = true
                            currentRowCells.clear()
                        }
                        "tc" -> if (tableDepth == 1 && inTableRow) {
                            inTableCell = true
                            currentCellText.setLength(0)
                        }
                        "p" -> if (inBody) {
                            if (inTableCell && currentCellText.isNotEmpty()) {
                                currentCellText.append("\n")
                            }
                            if (tableDepth == 0) {
                                inParagraph = true
                                pHeading = 0
                                pBullet = false
                                pAlign = DocAlign.LEFT
                                pRuns.clear()
                            }
                        }
                        "pPr" -> if (inParagraph) inPPr = true
                        "pStyle" -> if (inPPr) {
                            val v = attrVal("val")?.lowercase() ?: ""
                            pHeading = when {
                                v.contains("heading1") || v == "title" || v == "1" -> 1
                                v.contains("heading2") || v == "subtitle" || v == "2" -> 2
                                v.contains("heading3") || v == "3" -> 3
                                else -> 0
                            }
                        }
                        "numPr" -> if (inPPr) pBullet = true
                        "jc" -> if (inPPr) {
                            pAlign = when (attrVal("val")?.lowercase()) {
                                "center" -> DocAlign.CENTER
                                "right", "end" -> DocAlign.RIGHT
                                "both", "distribute" -> DocAlign.JUSTIFY
                                else -> DocAlign.LEFT
                            }
                        }
                        "r" -> if (inParagraph) {
                            inRun = true
                            rBold = false
                            rItalic = false
                            rUnderline = false
                            rColor = null
                            rSizeSp = null
                            rText.setLength(0)
                        }
                        "rPr" -> if (inRun) inRPr = true
                        "b" -> if (inRPr) {
                            val v = attrVal("val")
                            rBold = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "i" -> if (inRPr) {
                            val v = attrVal("val")
                            rItalic = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "u" -> if (inRPr) {
                            val v = attrVal("val")
                            rUnderline = v == null || !v.equals("none", true)
                        }
                        "color" -> if (inRPr) {
                            val v = attrVal("val")
                            if (v != null && !v.equals("auto", true)) rColor = v
                        }
                        "sz" -> if (inRPr) {
                            val halfPts = attrVal("val")?.toFloatOrNull()
                            if (halfPts != null && halfPts > 0) rSizeSp = halfPts / 2f
                        }
                        "t" -> if (inRun || inTableCell) inText = true
                        "br" -> if (inRun) rText.append("\n") else if (inTableCell) currentCellText.append("\n")
                        "tab" -> if (inRun) rText.append("\t") else if (inTableCell) currentCellText.append(" ")
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) {
                        val txt = parser.text ?: ""
                        if (inTableCell && tableDepth == 1) {
                            currentCellText.append(txt)
                        } else if (inRun) {
                            rText.append(txt)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inText = false
                        "rPr" -> inRPr = false
                        "r" -> if (inRun) {
                            flushRun()
                            inRun = false
                        }
                        "pPr" -> inPPr = false
                        "p" -> if (inParagraph && tableDepth == 0) {
                            val cleanRuns = if (pRuns.isEmpty()) listOf(DocRun("")) else pRuns.toList()
                            blocks.add(
                                DocBlock.Paragraph(
                                    id = nextId++,
                                    runs = cleanRuns,
                                    headingLevel = pHeading,
                                    isBullet = pBullet,
                                    align = pAlign
                                )
                            )
                            inParagraph = false
                        }
                        "tc" -> if (tableDepth == 1 && inTableCell) {
                            currentRowCells.add(currentCellText.toString().trim())
                            inTableCell = false
                        }
                        "tr" -> if (tableDepth == 1 && inTableRow) {
                            if (currentRowCells.isNotEmpty()) {
                                currentTableRows.add(currentRowCells.toList())
                            }
                            inTableRow = false
                        }
                        "tbl" -> if (tableDepth > 0) {
                            if (tableDepth == 1 && currentTableRows.isNotEmpty()) {
                                blocks.add(DocBlock.Table(nextId++, currentTableRows.toList()))
                            }
                            tableDepth--
                        }
                        "body" -> inBody = false
                    }
                }
            }
            eventType = parser.next()
        }
        return blocks
    }

    /**
     * Converts editable structured blocks back into a valid OOXML .docx ZIP stream
     * compatible with Microsoft Word, Google Docs, and LibreOffice.
     */
    fun write(blocks: List<DocBlock>, title: String = "Document", outputStream: OutputStream) {
        val nowIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val docXml = buildDocumentXml(blocks)
        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
</Types>"""

        val rootRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>"""

        val docRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>
        <w:sz w:val="22"/>
        <w:szCs w:val="22"/>
      </w:rPr>
    </w:rPrDefault>
    <w:pPrDefault>
      <w:pPr>
        <w:spacing w:after="120" w:line="276" w:lineRule="auto"/>
      </w:pPr>
    </w:pPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="240" w:after="120"/></w:pPr>
    <w:rPr><w:b/><w:color w:val="1E56A0"/><w:sz w:val="36"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="200" w:after="80"/></w:pPr>
    <w:rPr><w:b/><w:color w:val="1A1D23"/><w:sz w:val="28"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading3">
    <w:name w:val="heading 3"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="160" w:after="60"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="24"/></w:rPr>
  </w:style>
</w:styles>"""

        val coreXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
  xmlns:dc="http://purl.org/dc/elements/1.1/"
  xmlns:dcterms="http://purl.org/dc/terms/"
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <dc:title>${escapeXml(title)}</dc:title>
  <dc:creator>DocHub</dc:creator>
  <dcterms:created xsi:type="dcterms:W3CDTF">$nowIso</dcterms:created>
  <dcterms:modified xsi:type="dcterms:W3CDTF">$nowIso</dcterms:modified>
</cp:coreProperties>"""

        ZipOutputStream(outputStream).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            putText("[Content_Types].xml", contentTypesXml)
            putText("_rels/.rels", rootRelsXml)
            putText("word/_rels/document.xml.rels", docRelsXml)
            putText("word/styles.xml", stylesXml)
            putText("docProps/core.xml", coreXml)
            putText("word/document.xml", docXml)
        }
    }

    fun writeToBytes(blocks: List<DocBlock>, title: String = "Document"): ByteArray {
        val baos = ByteArrayOutputStream()
        write(blocks, title, baos)
        return baos.toByteArray()
    }

    private fun buildDocumentXml(blocks: List<DocBlock>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
        sb.append("<w:body>")
        for (block in blocks) {
            when (block) {
                is DocBlock.Paragraph -> {
                    sb.append("<w:p>")
                    sb.append("<w:pPr>")
                    if (block.headingLevel in 1..3) {
                        sb.append("""<w:pStyle w:val="Heading${block.headingLevel}"/>""")
                    }
                    when (block.align) {
                        DocAlign.CENTER -> sb.append("""<w:jc w:val="center"/>""")
                        DocAlign.RIGHT -> sb.append("""<w:jc w:val="right"/>""")
                        DocAlign.JUSTIFY -> sb.append("""<w:jc w:val="both"/>""")
                        DocAlign.LEFT -> Unit
                    }
                    if (block.isBullet) {
                        sb.append("""<w:ind w:left="420" w:hanging="220"/>""")
                    }
                    sb.append("</w:pPr>")

                    val runsToWrite = if (block.isBullet) {
                        listOf(DocRun("• ", bold = true)) + block.runs
                    } else block.runs

                    for (run in runsToWrite) {
                        val lines = run.text.split("\n")
                        lines.forEachIndexed { lineIdx, segment ->
                            sb.append("<w:r>")
                            val hasProps = run.bold || run.italic || run.underline || run.colorHex != null || run.sizeSp != null
                            if (hasProps) {
                                sb.append("<w:rPr>")
                                if (run.bold) sb.append("<w:b/>")
                                if (run.italic) sb.append("<w:i/>")
                                if (run.underline) sb.append("""<w:u w:val="single"/>""")
                                run.colorHex?.let { sb.append("""<w:color w:val="${it.trimStart('#')}"/>""") }
                                run.sizeSp?.let {
                                    val halfPts = (it * 2).toInt().coerceIn(12, 144)
                                    sb.append("""<w:sz w:val="$halfPts"/>""")
                                }
                                sb.append("</w:rPr>")
                            }
                            if (lineIdx > 0) sb.append("<w:br/>")
                            sb.append("""<w:t xml:space="preserve">""")
                            sb.append(escapeXml(segment))
                            sb.append("</w:t></w:r>")
                        }
                    }
                    sb.append("</w:p>")
                }
                is DocBlock.Table -> {
                    sb.append("<w:tbl>")
                    sb.append("""<w:tblPr><w:tblBorders>
                        <w:top w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>
                        <w:left w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>
                        <w:bottom w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>
                        <w:right w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>
                        <w:insideH w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>
                        <w:insideV w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>
                    </w:tblBorders></w:tblPr>""")
                    block.rows.forEachIndexed { rIdx, row ->
                        sb.append("<w:tr>")
                        for (cell in row) {
                            sb.append("<w:tc><w:tcPr>")
                            if (rIdx == 0) sb.append("""<w:shd w:val="clear" w:color="auto" w:fill="E6EFFA"/>""")
                            sb.append("</w:tcPr><w:p><w:r>")
                            if (rIdx == 0) sb.append("<w:rPr><w:b/></w:rPr>")
                            sb.append("""<w:t xml:space="preserve">${escapeXml(cell)}</w:t></w:r></w:p></w:tc>""")
                        }
                        sb.append("</w:tr>")
                    }
                    sb.append("</w:tbl>")
                }
            }
        }
        sb.append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>""")
        sb.append("</w:body></w:document>")
        return sb.toString()
    }

    /**
     * Parses simple markdown-lite editor text (# H1, ## H2, ### H3, • bullet, **bold**, *italic*)
     * into structured DocBlock paragraphs for clean saving to .DOCX / .DOC.
     */
    fun blocksFromPlainEditorText(text: String, defaultAlign: DocAlign = DocAlign.LEFT): List<DocBlock> {
        var id = 1L
        val lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        return lines.map { rawLine ->
            val trimmed = rawLine.trimStart()
            val headingLevel: Int
            val isBullet: Boolean
            val content: String
            when {
                trimmed.startsWith("### ") -> {
                    headingLevel = 3; isBullet = false; content = trimmed.removePrefix("### ")
                }
                trimmed.startsWith("## ") -> {
                    headingLevel = 2; isBullet = false; content = trimmed.removePrefix("## ")
                }
                trimmed.startsWith("# ") -> {
                    headingLevel = 1; isBullet = false; content = trimmed.removePrefix("# ")
                }
                trimmed.startsWith("• ") -> {
                    headingLevel = 0; isBullet = true; content = trimmed.removePrefix("• ")
                }
                trimmed.startsWith("- ") -> {
                    headingLevel = 0; isBullet = true; content = trimmed.removePrefix("- ")
                }
                else -> {
                    headingLevel = 0; isBullet = false; content = rawLine
                }
            }
            DocBlock.Paragraph(
                id = id++,
                runs = parseInlineRuns(content, isHeading = headingLevel > 0),
                headingLevel = headingLevel,
                isBullet = isBullet,
                align = defaultAlign
            )
        }
    }

    private fun parseInlineRuns(text: String, isHeading: Boolean): List<DocRun> {
        if (text.isEmpty()) return listOf(DocRun("", bold = isHeading))
        val runs = ArrayList<DocRun>()
        var i = 0
        val buf = StringBuilder()
        var bold = isHeading
        var italic = false
        var underline = false

        fun flush() {
            if (buf.isNotEmpty()) {
                runs.add(DocRun(buf.toString(), bold = bold, italic = italic, underline = underline))
                buf.setLength(0)
            }
        }

        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    flush(); bold = !bold; i += 2
                }
                text.startsWith("__", i) -> {
                    flush(); underline = !underline; i += 2
                }
                text[i] == '*' && (i + 1 < text.length && text[i + 1] != ' ' || italic) -> {
                    flush(); italic = !italic; i += 1
                }
                else -> {
                    buf.append(text[i]); i += 1
                }
            }
        }
        flush()
        return if (runs.isEmpty()) listOf(DocRun(text, bold = isHeading)) else runs
    }

    private fun escapeXml(s: String): String {
        val out = StringBuilder(s.length + 16)
        for (ch in s) {
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> {
                    if (ch == '\t' || ch == '\n' || ch == '\r' || ch.code >= 0x20) out.append(ch)
                }
            }
        }
        return out.toString()
    }
}
