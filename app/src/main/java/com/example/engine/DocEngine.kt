package com.example.engine

import androidx.core.text.HtmlCompat
import com.example.model.DocAlign
import com.example.model.DocBlock
import com.example.model.DocRun
import com.example.model.ParsedWordDocument
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

/**
 * Handles reading legacy binary .doc (Word 97-2003 OLE2 CFBF), RTF-based .doc,
 * HTML-based .doc, ZIP-disguised .docx, and plain text files.
 * Writing .doc produces standards-compliant Unicode RTF (with full Vietnamese \uN? escapes)
 * that opens cleanly in Microsoft Word, Google Docs, LibreOffice, and DocHub.
 */
object DocEngine {

    fun readAnyWordFile(bytes: ByteArray, fileExtension: String): ParsedWordDocument {
        if (bytes.isEmpty()) {
            return ParsedWordDocument(
                blocks = listOf(DocBlock.Paragraph(1L, listOf(DocRun("")))),
                sourceFormat = fileExtension.uppercase().ifBlank { "DOC" }
            )
        }
        // 1. Check ZIP signature (actual DOCX, even if renamed .doc)
        if (DocxEngine.isZip(bytes)) {
            return DocxEngine.read(bytes)
        }
        // 2. Check OLE2 CFBF signature (genuine Word 97-2003 binary .doc)
        if (CfbfReader.isCfbf(bytes)) {
            return readOle2Doc(bytes)
        }
        // 3. Check RTF header
        val head = String(bytes, 0, bytes.size.coerceAtMost(256), Charsets.ISO_8859_1).trimStart()
        if (head.startsWith("{\\rtf", ignoreCase = true)) {
            val text = parseRtfToText(bytes)
            val blocks = DocxEngine.blocksFromPlainEditorText(text)
            return ParsedWordDocument(blocks = blocks, sourceFormat = "DOC (RTF)")
        }
        // 4. Check HTML saved with .doc extension
        if (head.startsWith("<html", ignoreCase = true) || head.startsWith("<!doctype html", ignoreCase = true) || head.startsWith("<?xml", ignoreCase = true)) {
            val raw = String(bytes, Charsets.UTF_8)
            val spanned = HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT)
            val blocks = DocxEngine.blocksFromPlainEditorText(spanned.toString().trim())
            return ParsedWordDocument(blocks = blocks, sourceFormat = "DOC (HTML)")
        }
        // 5. Fallback: UTF-8 / UTF-16 plain text
        val decoded = decodeSmartText(bytes)
        return ParsedWordDocument(
            blocks = DocxEngine.blocksFromPlainEditorText(decoded),
            sourceFormat = if (fileExtension.equals("txt", true)) "TXT" else "DOC (Văn bản)"
        )
    }

    private fun readOle2Doc(bytes: ByteArray): ParsedWordDocument {
        return try {
            val cfbf = CfbfReader(bytes)
            val wordDoc = cfbf.getStream("WordDocument")
                ?: return ParsedWordDocument(
                    blocks = listOf(DocBlock.Paragraph(1L, listOf(DocRun("Không tìm thấy luồng WordDocument trong tệp .doc.")))),
                    sourceFormat = "DOC (Binary)",
                    isLegacyBinaryDoc = true,
                    warningMessage = "Tệp OLE2 không chứa nội dung Word 97–2003 hợp lệ."
                )
            val text = extractWord97Text(cfbf, wordDoc)
            val cleaned = cleanWordControlChars(text)
            val blocks = DocxEngine.blocksFromPlainEditorText(cleaned)
            ParsedWordDocument(
                blocks = if (blocks.isEmpty()) listOf(DocBlock.Paragraph(1L, listOf(DocRun("")))) else blocks,
                sourceFormat = "DOC (Word 97–2003)",
                isLegacyBinaryDoc = true,
                warningMessage = "Khi lưu chỉnh sửa, ứng dụng khuyên dùng định dạng .DOCX để giữ bố cục hiện đại tốt nhất."
            )
        } catch (e: Exception) {
            ParsedWordDocument(
                blocks = listOf(DocBlock.Paragraph(1L, listOf(DocRun("Lỗi đọc tệp .doc: ${e.message ?: "không xác định"}")))),
                sourceFormat = "DOC (Binary)",
                isLegacyBinaryDoc = true,
                warningMessage = "Tệp .doc có thể bị mã hóa hoặc hỏng."
            )
        }
    }

    private fun extractWord97Text(cfbf: CfbfReader, wordDoc: ByteArray): String {
        if (wordDoc.size < 0x1A2) return extractFallbackText(wordDoc)
        val fib = ByteBuffer.wrap(wordDoc).order(ByteOrder.LITTLE_ENDIAN)
        val flags = fib.getShort(0x0A).toInt() and 0xFFFF
        val whichTable = if ((flags and 0x0200) != 0) "1Table" else "0Table"
        val tableStream = cfbf.getStream(whichTable) ?: cfbf.getStream("1Table") ?: cfbf.getStream("0Table")

        // ccpText is at offset 0x4C inside FibRgLw97 (which starts at 0x40 in standard Word97+ FIB)
        val ccpText = runCatching { fib.getInt(0x4C) }.getOrDefault(0)
        // fcClx & lcbClx inside FibRgFcLcb97 (offset 0x1A2, length 0x1A6)
        if (tableStream != null && wordDoc.size >= 0x1AA) {
            val fcClx = fib.getInt(0x1A2)
            val lcbClx = fib.getInt(0x1A6)
            if (fcClx >= 0 && lcbClx > 0 && fcClx + lcbClx <= tableStream.size) {
                val parsed = parsePieceTable(tableStream, fcClx, lcbClx, wordDoc, ccpText)
                if (parsed.isNotBlank()) return parsed
            }
        }
        return extractFallbackText(wordDoc)
    }

    private fun parsePieceTable(
        tableStream: ByteArray,
        fcClx: Int,
        lcbClx: Int,
        wordDoc: ByteArray,
        ccpText: Int
    ): String {
        val end = fcClx + lcbClx
        var pos = fcClx
        // Skip Prc records (type 0x01) to locate Pcdt (type 0x02)
        while (pos < end) {
            val clxt = tableStream[pos].toInt() and 0xFF
            if (clxt == 0x01) {
                if (pos + 3 > end) return ""
                val cbGrpprl = ByteBuffer.wrap(tableStream, pos + 1, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                pos += 3 + cbGrpprl
            } else if (clxt == 0x02) {
                if (pos + 5 > end) return ""
                val lcb = ByteBuffer.wrap(tableStream, pos + 1, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val plcStart = pos + 5
                if (lcb <= 4 || plcStart + lcb > tableStream.size) return ""
                // PlcPcd has (n+1) 4-byte CPs + n 8-byte PCDs => lcb = 12*n + 4
                val n = (lcb - 4) / 12
                if (n <= 0) return ""
                val tBuf = ByteBuffer.wrap(tableStream).order(ByteOrder.LITTLE_ENDIAN)
                val cpBase = plcStart
                val pcdBase = plcStart + (n + 1) * 4
                val sb = StringBuilder()
                val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)

                for (i in 0 until n) {
                    val cpStart = tBuf.getInt(cpBase + i * 4)
                    val cpEnd = tBuf.getInt(cpBase + (i + 1) * 4)
                    val charCount = cpEnd - cpStart
                    if (charCount <= 0) continue

                    val pcdOffset = pcdBase + i * 8
                    val fcRaw = tBuf.getInt(pcdOffset + 2)
                    val isCompressed = (fcRaw and 0x40000000) != 0
                    val fcVal = fcRaw and 0x3FFFFFFF

                    if (isCompressed) {
                        val byteStart = fcVal / 2
                        val byteLen = charCount
                        if (byteStart in 0..wordDoc.size) {
                            val actual = byteLen.coerceAtMost(wordDoc.size - byteStart)
                            if (actual > 0) sb.append(String(wordDoc, byteStart, actual, cp1252))
                        }
                    } else {
                        val byteStart = fcVal
                        val byteLen = charCount * 2
                        if (byteStart in 0..wordDoc.size) {
                            val actual = byteLen.coerceAtMost(wordDoc.size - byteStart)
                            if (actual >= 2) sb.append(String(wordDoc, byteStart, actual - (actual % 2), Charsets.UTF_16LE))
                        }
                    }
                    if (ccpText > 0 && sb.length >= ccpText) break
                }
                return if (ccpText in 1..sb.length) sb.substring(0, ccpText) else sb.toString()
            } else {
                break
            }
        }
        return ""
    }

    private fun extractFallbackText(wordDoc: ByteArray): String {
        val sb = StringBuilder()
        var i = 0x800.coerceAtMost(wordDoc.size)
        val runBuf = StringBuilder()
        while (i + 1 < wordDoc.size) {
            val lo = wordDoc[i].toInt() and 0xFF
            val hi = wordDoc[i + 1].toInt() and 0xFF
            val ch = ((hi shl 8) or lo).toChar()
            if (ch == '\r' || ch == '\n' || ch == '\t' || (ch.code in 0x20..0x7E) || (ch.code in 0x00C0..0x1EF9)) {
                runBuf.append(if (ch == '\r') '\n' else ch)
            } else {
                if (runBuf.length >= 6) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(runBuf.toString().trim())
                }
                runBuf.setLength(0)
            }
            i += 2
        }
        if (runBuf.length >= 6) sb.append(runBuf.toString().trim())
        return sb.toString()
    }

    private fun cleanWordControlChars(raw: String): String {
        val sb = StringBuilder(raw.length)
        var inField = false
        for (ch in raw) {
            when (ch.code) {
                0x13 -> inField = true // field begin
                0x14 -> inField = false // field separator (display value follows)
                0x15 -> inField = false // field end
                0x0D, 0x0B -> sb.append('\n')
                0x07 -> sb.append(" | ") // table cell separator
                0x09 -> sb.append('\t')
                0x0C -> sb.append("\n\n")
                0x01, 0x02, 0x03, 0x04, 0x05, 0x08, 0x1E, 0x1F -> Unit
                else -> if (!inField && (ch.code >= 0x20 || ch == '\n')) sb.append(ch)
            }
        }
        return sb.toString()
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    /**
     * Parses RTF (including Unicode \uN? escapes used for Vietnamese text) into plain text.
     */
    private fun parseRtfToText(bytes: ByteArray): String {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val out = StringBuilder()
        var i = 0
        var groupDepth = 0
        var skipDepth = Int.MAX_VALUE
        var ucSkip = 1
        val skipGroups = setOf("fonttbl", "colortbl", "stylesheet", "info", "header", "footer", "pict", "generator")

        while (i < raw.length) {
            val c = raw[i]
            when (c) {
                '{' -> {
                    groupDepth++
                    // Check destination to ignore
                    val peek = raw.substring(i + 1, (i + 20).coerceAtMost(raw.length))
                    if (peek.startsWith("\\*") || skipGroups.any { peek.startsWith("\\$it") && (peek.length == it.length + 1 || !peek[it.length + 1].isLetter()) }) {
                        if (skipDepth == Int.MAX_VALUE) skipDepth = groupDepth
                    }
                    i++
                }
                '}' -> {
                    if (groupDepth == skipDepth) skipDepth = Int.MAX_VALUE
                    groupDepth = (groupDepth - 1).coerceAtLeast(0)
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= raw.length) break
                    val next = raw[i]
                    if (next == '\'' && i + 2 < raw.length) {
                        val hex = raw.substring(i + 1, i + 3).toIntOrNull(16)
                        if (groupDepth < skipDepth && hex != null) out.append(hex.toChar())
                        i += 3
                    } else if (next == '\\' || next == '{' || next == '}') {
                        if (groupDepth < skipDepth) out.append(next)
                        i++
                    } else if (next == '~') {
                        if (groupDepth < skipDepth) out.append(' ')
                        i++
                    } else if (next == '\n' || next == '\r') {
                        if (groupDepth < skipDepth) out.append('\n')
                        i++
                    } else if (next.isLetter()) {
                        val wordStart = i
                        while (i < raw.length && raw[i].isLetter()) i++
                        val word = raw.substring(wordStart, i)
                        val numStart = i
                        if (i < raw.length && raw[i] == '-') i++
                        while (i < raw.length && raw[i].isDigit()) i++
                        val numStr = if (i > numStart) raw.substring(numStart, i) else null
                        if (i < raw.length && raw[i] == ' ') i++ // delimiter space

                        if (groupDepth < skipDepth) {
                            when (word) {
                                "par", "line" -> out.append('\n')
                                "tab" -> out.append('\t')
                                "uc" -> ucSkip = numStr?.toIntOrNull()?.coerceIn(0, 8) ?: 1
                                "u" -> {
                                    val code = numStr?.toIntOrNull()
                                    if (code != null) {
                                        val unicode = if (code < 0) code + 65536 else code
                                        out.append(unicode.toChar())
                                    }
                                    // Skip fallback bytes
                                    var skipped = 0
                                    while (skipped < ucSkip && i < raw.length) {
                                        if (raw[i] == '\\' && i + 3 < raw.length && raw[i + 1] == '\'') {
                                            i += 4
                                        } else {
                                            i++
                                        }
                                        skipped++
                                    }
                                }
                            }
                        }
                    } else {
                        i++
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (groupDepth < skipDepth) out.append(c)
                    i++
                }
            }
        }
        return out.toString().trim()
    }

    /**
     * Writes structured blocks as a Unicode RTF document with .doc compatibility.
     * Opens cleanly in Microsoft Word, Google Docs, LibreOffice, and DocHub with full Vietnamese diacritics!
     */
    fun writeDocRtf(blocks: List<DocBlock>, outputStream: OutputStream) {
        val sb = StringBuilder()
        sb.append("""{\rtf1\ansi\ansicpg1252\deff0\nouicompat""")
        sb.append("""{\fonttbl{\f0\fnil\fcharset0 Calibri;}{\f1\fnil\fcharset0 Times New Roman;}}""")
        sb.append("""{\colortbl ;\red30\green86\blue160;\red26\green29\blue35;}""")
        sb.append("""\viewkind4\uc1\pard\sa120\sl276\slmult1\f0\fs22 """)

        blocks.forEachIndexed { idx, block ->
            if (idx > 0) sb.append("\\par\n")
            sb.append("\\pard\\sa120\\sl276\\slmult1")
            when (block) {
                is DocBlock.Paragraph -> {
                    when (block.align) {
                        DocAlign.CENTER -> sb.append("\\qc")
                        DocAlign.RIGHT -> sb.append("\\qr")
                        DocAlign.JUSTIFY -> sb.append("\\qj")
                        DocAlign.LEFT -> sb.append("\\ql")
                    }
                    when (block.headingLevel) {
                        1 -> sb.append("\\cf1\\b\\fs36 ")
                        2 -> sb.append("\\cf2\\b\\fs28 ")
                        3 -> sb.append("\\cf2\\b\\fs24 ")
                        else -> sb.append("\\cf2\\fs22 ")
                    }
                    if (block.isBullet) sb.append("\\u8226? ")
                    for (run in block.runs) {
                        val isBold = run.bold || block.headingLevel > 0
                        if (isBold && block.headingLevel == 0) sb.append("\\b ")
                        if (run.italic) sb.append("\\i ")
                        if (run.underline) sb.append("\\ul ")
                        sb.append(escapeRtfUnicode(run.text))
                        if (run.underline) sb.append("\\ulnone ")
                        if (run.italic) sb.append("\\i0 ")
                        if (isBold && block.headingLevel == 0) sb.append("\\b0 ")
                    }
                    if (block.headingLevel > 0) sb.append("\\b0\\fs22 ")
                }
                is DocBlock.Table -> {
                    block.rows.forEachIndexed { rIdx, row ->
                        if (rIdx > 0) sb.append("\\par ")
                        sb.append("\\b0 ").append(escapeRtfUnicode(row.joinToString("  |  ")))
                    }
                }
            }
        }
        sb.append("\n}")
        outputStream.write(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    private fun escapeRtfUnicode(text: String): String {
        val out = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '{' -> out.append("\\{")
                '}' -> out.append("\\}")
                '\n' -> out.append("\\line ")
                '\t' -> out.append("\\tab ")
                else -> {
                    if (ch.code < 128) out.append(ch)
                    else {
                        val signed = ch.code.toShort().toInt()
                        out.append("\\u").append(signed).append('?')
                    }
                }
            }
        }
        return out.toString()
    }

    private fun decodeSmartText(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }
}
