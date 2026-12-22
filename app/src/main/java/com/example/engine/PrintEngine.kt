package com.example.engine

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import com.example.model.DocAlign
import com.example.model.DocBlock
import com.example.model.ParsedPresentation
import com.example.model.ParsedSpreadsheet
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class PaperSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792),
    A5("A5", 420, 595);

    fun toPrintMediaSize(): PrintAttributes.MediaSize = when (this) {
        A4 -> PrintAttributes.MediaSize.ISO_A4
        LETTER -> PrintAttributes.MediaSize.NA_LETTER
        A5 -> PrintAttributes.MediaSize.ISO_A5
    }
}

enum class PageMargin(val label: String, val pt: Float) {
    NARROW("Hẹp (12mm)", 34f),
    NORMAL("Chuẩn (20mm)", 56f),
    WIDE("Rộng (28mm)", 78f)
}

data class PrintSettings(
    val paperSize: PaperSize = PaperSize.A4,
    val landscape: Boolean = false,
    val margin: PageMargin = PageMargin.NORMAL,
    val grayscale: Boolean = false,
    val showPageNumbers: Boolean = true,
    val showHeaderTitle: Boolean = true,
    val fontScale: Float = 1f
) {
    val pageWidthPt: Int get() = if (landscape) paperSize.heightPt else paperSize.widthPt
    val pageHeightPt: Int get() = if (landscape) paperSize.widthPt else paperSize.heightPt
}

object PrintEngine {

    /**
     * Generates a pixel-accurate paginated PDF from DOC/DOCX blocks so Print Preview
     * and actual printing/PDF export are 100% identical.
     */
    fun generateWordPdf(
        blocks: List<DocBlock>,
        docTitle: String,
        settings: PrintSettings,
        outputFile: File
    ): Int {
        val pdf = PdfDocument()
        val pageW = settings.pageWidthPt
        val pageH = settings.pageHeightPt
        val margin = settings.margin.pt
        val contentW = (pageW - margin * 2).toInt().coerceAtLeast(100)
        val headerReserve = if (settings.showHeaderTitle) 24f else 0f
        val footerReserve = if (settings.showPageNumbers) 24f else 0f
        val contentTop = margin + headerReserve
        val contentBottom = pageH - margin - footerReserve

        val inkColor = if (settings.grayscale) Color.rgb(25, 25, 25) else Color.rgb(26, 29, 35)
        val primaryColor = if (settings.grayscale) Color.rgb(40, 40, 40) else Color.rgb(30, 86, 160)
        val mutedColor = Color.rgb(110, 115, 125)
        val tableHeaderBg = if (settings.grayscale) Color.rgb(232, 232, 232) else Color.rgb(230, 239, 250)
        val borderColor = Color.rgb(195, 198, 204)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor; textSize = 9.5f; typeface = Typeface.DEFAULT
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor; textSize = 9.5f; textAlign = Paint.Align.CENTER
        }
        val linePaint = Paint().apply { color = borderColor; strokeWidth = 0.7f }
        val cellBgPaint = Paint()

        // Measure all pages first into a draw-callback list so we know exact total page count for "Trang X / Y"
        val pages = ArrayList<MutableList<(Canvas) -> Unit>>()
        var currentOps = ArrayList<(Canvas) -> Unit>()
        var cursorY = contentTop

        fun startNewPage() {
            if (currentOps.isNotEmpty() || pages.isEmpty()) {
                pages.add(currentOps)
            }
            currentOps = ArrayList()
            cursorY = contentTop
        }

        // First page
        pages.add(currentOps)

        for (block in blocks) {
            when (block) {
                is DocBlock.Paragraph -> {
                    val baseSizePt = when (block.headingLevel) {
                        1 -> 19f
                        2 -> 14.5f
                        3 -> 12.5f
                        else -> 11f
                    } * settings.fontScale

                    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (block.headingLevel == 1) primaryColor else inkColor
                        textSize = baseSizePt
                        typeface = if (block.headingLevel > 0) {
                            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        } else Typeface.DEFAULT
                    }

                    val ssb = SpannableStringBuilder()
                    val indentPx = if (block.isBullet) 14f else 0f
                    if (block.isBullet) {
                        val bStart = ssb.length
                        ssb.append("•  ")
                        ssb.setSpan(StyleSpan(Typeface.BOLD), bStart, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        ssb.setSpan(ForegroundColorSpan(primaryColor), bStart, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    for (run in block.runs) {
                        val start = ssb.length
                        ssb.append(run.text)
                        val end = ssb.length
                        if (end > start) {
                            val style = when {
                                (run.bold || block.headingLevel > 0) && run.italic -> Typeface.BOLD_ITALIC
                                run.bold || block.headingLevel > 0 -> Typeface.BOLD
                                run.italic -> Typeface.ITALIC
                                else -> Typeface.NORMAL
                            }
                            if (style != Typeface.NORMAL) {
                                ssb.setSpan(StyleSpan(style), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (run.underline) {
                                ssb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                            if (!settings.grayscale && run.colorHex != null) {
                                runCatching {
                                    Color.parseColor("#${run.colorHex.trimStart('#')}")
                                }.getOrNull()?.let { c ->
                                    ssb.setSpan(ForegroundColorSpan(c), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                }
                            }
                        }
                    }

                    val alignment = when (block.align) {
                        DocAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                        DocAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                        else -> Layout.Alignment.ALIGN_NORMAL
                    }
                    val layoutWidth = (contentW - indentPx).toInt().coerceAtLeast(60)
                    val layout = StaticLayout.Builder.obtain(ssb, 0, ssb.length, paint, layoutWidth)
                        .setAlignment(alignment)
                        .setLineSpacing(2.5f * settings.fontScale, 1.18f)
                        .setIncludePad(false)
                        .build()

                    val spaceBefore = when (block.headingLevel) {
                        1 -> 6f
                        2 -> 10f
                        3 -> 8f
                        else -> 0f
                    }
                    val spaceAfter = when (block.headingLevel) {
                        1 -> 8f
                        2 -> 5f
                        else -> 5f
                    }
                    val totalH = spaceBefore + layout.height + spaceAfter

                    if (cursorY + totalH > contentBottom && cursorY > contentTop + 2f) {
                        startNewPage()
                    }
                    val drawX = margin + indentPx
                    val drawY = cursorY + spaceBefore
                    currentOps.add { c ->
                        c.save()
                        c.translate(drawX, drawY)
                        layout.draw(c)
                        c.restore()
                    }
                    cursorY += totalH
                }

                is DocBlock.Table -> {
                    val colCount = block.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                    val colW = contentW.toFloat() / colCount
                    val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = inkColor
                        textSize = 9.5f * settings.fontScale
                    }
                    val headerCellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = inkColor
                        textSize = 9.5f * settings.fontScale
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    val cellPad = 5f

                    cursorY += 4f
                    block.rows.forEachIndexed { rIdx, row ->
                        val isHeader = rIdx == 0
                        val p = if (isHeader) headerCellPaint else cellPaint
                        val layouts = (0 until colCount).map { cIdx ->
                            val txt = row.getOrElse(cIdx) { "" }
                            StaticLayout.Builder.obtain(txt, 0, txt.length, p, (colW - cellPad * 2).toInt().coerceAtLeast(24))
                                .setLineSpacing(1f, 1.1f)
                                .setIncludePad(false)
                                .build()
                        }
                        val rowH = (layouts.maxOfOrNull { it.height } ?: 12) + cellPad * 2
                        if (cursorY + rowH > contentBottom && cursorY > contentTop + 2f) {
                            startNewPage()
                        }
                        val topY = cursorY
                        currentOps.add { c ->
                            for (cIdx in 0 until colCount) {
                                val leftX = margin + cIdx * colW
                                if (isHeader) {
                                    cellBgPaint.color = tableHeaderBg
                                    c.drawRect(leftX, topY, leftX + colW, topY + rowH, cellBgPaint)
                                }
                                c.drawRect(leftX, topY, leftX + colW, topY + rowH, linePaint.apply { style = Paint.Style.STROKE })
                                c.save()
                                c.translate(leftX + cellPad, topY + cellPad)
                                layouts[cIdx].draw(c)
                                c.restore()
                            }
                        }
                        cursorY += rowH
                    }
                    cursorY += 8f
                }
            }
        }

        val totalPages = pages.size
        pages.forEachIndexed { idx, ops ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            if (settings.showHeaderTitle) {
                val safeTitle = docTitle.take(65)
                canvas.drawText(safeTitle, margin, margin + 10f, headerPaint)
                canvas.drawLine(margin, margin + 15f, pageW - margin, margin + 15f, linePaint)
            }

            ops.forEach { op -> op(canvas) }

            if (settings.showPageNumbers) {
                val footY = pageH - margin + 12f
                canvas.drawLine(margin, pageH - margin - 6f, pageW - margin, pageH - margin - 6f, linePaint)
                canvas.drawText("Trang ${idx + 1} / $totalPages", pageW / 2f, footY, footerPaint)
            }
            pdf.finishPage(page)
        }

        FileOutputStream(outputFile).use { pdf.writeTo(it) }
        pdf.close()
        return totalPages
    }

    /**
     * Generates a clean printable PDF from a spreadsheet sheet.
     */
    fun generateSpreadsheetPdf(
        spreadsheet: ParsedSpreadsheet,
        docTitle: String,
        settings: PrintSettings,
        outputFile: File
    ): Int {
        val sheet = spreadsheet.sheets.firstOrNull()
        val blocks = if (sheet == null || sheet.rows.isEmpty()) {
            listOf(DocBlock.Paragraph(1L, listOf(com.example.model.DocRun("(Trang tính trống)"))))
        } else {
            val limitedCols = sheet.rows.map { r -> r.take(8) }
            listOf(
                DocBlock.Paragraph(
                    1L,
                    listOf(com.example.model.DocRun("Trang tính: ${sheet.name}", bold = true)),
                    headingLevel = 2
                ),
                DocBlock.Table(2L, limitedCols.take(120))
            )
        }
        return generateWordPdf(blocks, docTitle, settings, outputFile)
    }

    /**
     * Generates a clean printable PDF handout from a presentation (PPT/PPTX).
     */
    fun generatePresentationPdf(
        presentation: ParsedPresentation,
        docTitle: String,
        settings: PrintSettings,
        outputFile: File
    ): Int {
        val blocks = ArrayList<DocBlock>()
        var id = 1L
        presentation.slides.forEach { slide ->
            blocks.add(
                DocBlock.Paragraph(
                    id++,
                    listOf(com.example.model.DocRun("Slide ${slide.index}: ${slide.title}", bold = true)),
                    headingLevel = 2
                )
            )
            slide.bodyLines.forEach { line ->
                blocks.add(
                    DocBlock.Paragraph(
                        id++,
                        listOf(com.example.model.DocRun(line)),
                        isBullet = true
                    )
                )
            }
            slide.tables.forEach { t -> blocks.add(DocBlock.Table(id++, t.rows)) }
            if (slide.notes.isNotBlank()) {
                blocks.add(
                    DocBlock.Paragraph(
                        id++,
                        listOf(com.example.model.DocRun("Ghi chú: ${slide.notes}", italic = true))
                    )
                )
            }
        }
        if (blocks.isEmpty()) {
            blocks.add(DocBlock.Paragraph(1L, listOf(com.example.model.DocRun("(Không có nội dung slide)"))))
        }
        return generateWordPdf(blocks, docTitle, settings, outputFile)
    }

    /**
     * Generates a clean single-page printable PDF containing an image centered inside paper margins.
     */
    fun generateImagePdf(
        imageFile: File,
        docTitle: String,
        settings: PrintSettings,
        outputFile: File
    ): Int {
        val pdf = PdfDocument()
        val pageW = settings.pageWidthPt
        val pageH = settings.pageHeightPt
        val margin = settings.margin.pt
        val headerReserve = if (settings.showHeaderTitle) 24f else 0f
        val footerReserve = if (settings.showPageNumbers) 24f else 0f
        val availW = pageW - margin * 2
        val availH = pageH - margin * 2 - headerReserve - footerReserve

        val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 115, 125); textSize = 9.5f }
        if (settings.showHeaderTitle) {
            canvas.drawText(docTitle.take(65), margin, margin + 10f, mutedPaint)
        }

        val bmp = BitmapFactory.decodeFile(imageFile.absolutePath)
        if (bmp != null) {
            val scale = minOf(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
            val drawW = bmp.width * scale
            val drawH = bmp.height * scale
            val left = margin + (availW - drawW) / 2f
            val top = margin + headerReserve + (availH - drawH) / 2f
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            if (settings.grayscale) {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                paint.colorFilter = ColorMatrixColorFilter(cm)
            }
            canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), paint)
        }

        if (settings.showPageNumbers) {
            mutedPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("Trang 1 / 1", pageW / 2f, pageH - margin + 12f, mutedPaint)
        }
        pdf.finishPage(page)
        FileOutputStream(outputFile).use { pdf.writeTo(it) }
        pdf.close()
        return 1
    }

    /**
     * Launches Android's native Print Dialog via PrintManager using the generated PDF file.
     */
    fun sendPdfToPrintManager(
        activity: Activity,
        pdfFile: File,
        jobName: String,
        settings: PrintSettings
    ) {
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Không thể ghi dữ liệu in.")
                    return
                }
                runCatching {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                }.onFailure { err ->
                    callback?.onWriteFailed(err.message ?: "Lỗi ghi trang in.")
                }
            }
        }

        val mediaSize = settings.paperSize.toPrintMediaSize().let { base ->
            if (settings.landscape) base.asLandscape() else base.asPortrait()
        }
        val attrs = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setColorMode(
                if (settings.grayscale) PrintAttributes.COLOR_MODE_MONOCHROME
                else PrintAttributes.COLOR_MODE_COLOR
            )
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()

        printManager.print(jobName, adapter, attrs)
    }
}
