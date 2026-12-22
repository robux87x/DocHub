package com.example.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AudTeal
import com.example.ui.theme.AudTealContainer
import com.example.ui.theme.AudTealContainerDark
import com.example.ui.theme.AudTealDark
import com.example.ui.theme.DocBlue
import com.example.ui.theme.DocBlueContainer
import com.example.ui.theme.DocBlueContainerDark
import com.example.ui.theme.DocBlueDark
import com.example.ui.theme.ImgPlum
import com.example.ui.theme.ImgPlumContainer
import com.example.ui.theme.ImgPlumContainerDark
import com.example.ui.theme.ImgPlumDark
import com.example.ui.theme.PdfRed
import com.example.ui.theme.PdfRedContainer
import com.example.ui.theme.PdfRedContainerDark
import com.example.ui.theme.PdfRedDark
import com.example.ui.theme.PptOrange
import com.example.ui.theme.PptOrangeContainer
import com.example.ui.theme.PptOrangeContainerDark
import com.example.ui.theme.PptOrangeDark
import com.example.ui.theme.VidIndigo
import com.example.ui.theme.VidIndigoContainer
import com.example.ui.theme.VidIndigoContainerDark
import com.example.ui.theme.VidIndigoDark
import com.example.ui.theme.XlsGreen
import com.example.ui.theme.XlsGreenContainer
import com.example.ui.theme.XlsGreenContainerDark
import com.example.ui.theme.XlsGreenDark

enum class FileCategory(
    val label: String,
    val shortBadge: String,
    val extensions: Set<String>
) {
    DOC("DOC / DOCX", "DOC", setOf("doc", "docx", "rtf", "txt", "odt")),
    PDF("PDF", "PDF", setOf("pdf")),
    XLS("XLS / XLSX", "XLS", setOf("xls", "xlsx", "csv", "tsv")),
    PPT("PPT / PPTX", "PPT", setOf("ppt", "pptx")),
    IMG("Ảnh", "IMG", setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")),
    AUD("Âm thanh", "AUD", setOf("mp3", "wav", "m4a", "aac", "ogg", "flac")),
    VID("Video", "VID", setOf("mp4", "mkv", "webm", "3gp", "mov"));

    fun accentColor(darkTheme: Boolean): Color = when (this) {
        DOC -> if (darkTheme) DocBlueDark else DocBlue
        PDF -> if (darkTheme) PdfRedDark else PdfRed
        XLS -> if (darkTheme) XlsGreenDark else XlsGreen
        PPT -> if (darkTheme) PptOrangeDark else PptOrange
        IMG -> if (darkTheme) ImgPlumDark else ImgPlum
        AUD -> if (darkTheme) AudTealDark else AudTeal
        VID -> if (darkTheme) VidIndigoDark else VidIndigo
    }

    fun containerColor(darkTheme: Boolean): Color = when (this) {
        DOC -> if (darkTheme) DocBlueContainerDark else DocBlueContainer
        PDF -> if (darkTheme) PdfRedContainerDark else PdfRedContainer
        XLS -> if (darkTheme) XlsGreenContainerDark else XlsGreenContainer
        PPT -> if (darkTheme) PptOrangeContainerDark else PptOrangeContainer
        IMG -> if (darkTheme) ImgPlumContainerDark else ImgPlumContainer
        AUD -> if (darkTheme) AudTealContainerDark else AudTealContainer
        VID -> if (darkTheme) VidIndigoContainerDark else VidIndigoContainer
    }

    companion object {
        fun fromExtension(ext: String): FileCategory? {
            val clean = ext.lowercase().trimStart('.')
            return entries.firstOrNull { clean in it.extensions }
        }

        fun fromMimeType(mime: String?): FileCategory? {
            if (mime.isNullOrBlank()) return null
            val m = mime.lowercase()
            return when {
                m.contains("word") || m.contains("msword") || m == "application/rtf" || m == "text/plain" -> DOC
                m == "application/pdf" -> PDF
                m.contains("excel") || m.contains("spreadsheet") || m == "text/csv" || m == "text/tab-separated-values" -> XLS
                m.contains("powerpoint") || m.contains("presentation") -> PPT
                m.startsWith("image/") -> IMG
                m.startsWith("audio/") -> AUD
                m.startsWith("video/") -> VID
                else -> null
            }
        }
    }
}

enum class DocAlign { LEFT, CENTER, RIGHT, JUSTIFY }

@Immutable
data class DocRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val colorHex: String? = null,
    val sizeSp: Float? = null
)

@Immutable
sealed class DocBlock {
    @Immutable
    data class Paragraph(
        val id: Long,
        val runs: List<DocRun>,
        val headingLevel: Int = 0, // 0 = normal, 1 = H1, 2 = H2, 3 = H3
        val isBullet: Boolean = false,
        val align: DocAlign = DocAlign.LEFT
    ) : DocBlock() {
        val plainText: String get() = runs.joinToString("") { it.text }
    }

    @Immutable
    data class Table(
        val id: Long,
        val rows: List<List<String>>
    ) : DocBlock()
}

@Immutable
data class ParsedWordDocument(
    val blocks: List<DocBlock>,
    val sourceFormat: String, // "DOCX", "DOC (Binary)", "DOC (RTF)", "TEXT", etc.
    val isLegacyBinaryDoc: Boolean = false,
    val warningMessage: String? = null
) {
    fun toEditableText(): String {
        val sb = StringBuilder()
        blocks.forEachIndexed { idx, block ->
            if (idx > 0) sb.append("\n")
            when (block) {
                is DocBlock.Paragraph -> {
                    when {
                        block.headingLevel == 1 -> sb.append("# ")
                        block.headingLevel == 2 -> sb.append("## ")
                        block.headingLevel == 3 -> sb.append("### ")
                        block.isBullet -> sb.append("• ")
                    }
                    sb.append(block.plainText)
                }
                is DocBlock.Table -> {
                    block.rows.forEachIndexed { rIdx, row ->
                        if (rIdx > 0) sb.append("\n")
                        sb.append(row.joinToString(" | "))
                    }
                }
            }
        }
        return sb.toString()
    }
}

@Immutable
data class SpreadsheetSheet(
    val name: String,
    val rows: List<List<String>>,
    val maxColumns: Int
)

@Immutable
data class ParsedSpreadsheet(
    val sheets: List<SpreadsheetSheet>,
    val sourceFormat: String
)

@Immutable
data class SlideTable(
    val rows: List<List<String>>
)

@Immutable
data class PresentationSlide(
    val index: Int,
    val title: String,
    val bodyLines: List<String>,
    val tables: List<SlideTable> = emptyList(),
    val imageBytes: List<ByteArray> = emptyList(),
    val notes: String = ""
)

@Immutable
data class ParsedPresentation(
    val slides: List<PresentationSlide>,
    val sourceFormat: String
)

enum class SortOption(val label: String) {
    RECENT("Mở gần đây"),
    NAME("Tên A–Z"),
    SIZE("Dung lượng"),
    TYPE("Loại tệp")
}
