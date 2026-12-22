package com.example.engine

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.model.DocAlign
import com.example.model.DocBlock
import com.example.model.DocRun
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a small set of genuine starter files (.docx, .doc, .pdf, .xlsx, .pptx)
 * inside the app's private documents folder on first launch so users can immediately
 * inspect and test every viewer and editor offline.
 */
object StarterFilesGenerator {

    fun generateWelcomeFiles(docsDir: File): List<File> {
        if (!docsDir.exists()) docsDir.mkdirs()
        val created = ArrayList<File>()
        runCatching { created.add(createWelcomeDocx(File(docsDir, "Hướng dẫn DocHub.docx"))) }
        runCatching { created.add(createWelcomeDoc(File(docsDir, "Ghi chú nhanh.doc"))) }
        runCatching { created.add(createWelcomePdf(File(docsDir, "Giới thiệu DocHub.pdf"))) }
        runCatching { created.add(createSampleXlsx(File(docsDir, "Ngân sách mẫu.xlsx"))) }
        runCatching { created.add(createSamplePptx(File(docsDir, "Tổng quan dự án.pptx"))) }
        return created
    }

    private fun createWelcomeDocx(file: File): File {
        val blocks = listOf(
            DocBlock.Paragraph(1L, listOf(DocRun("Chào mừng đến với DocHub", bold = true)), headingLevel = 1),
            DocBlock.Paragraph(
                2L,
                listOf(
                    DocRun("DocHub giúp bạn "),
                    DocRun("xem nhanh 8 nhóm tệp phổ biến", bold = true),
                    DocRun(" và "),
                    DocRun("tạo, chỉnh sửa trực tiếp văn bản DOC / DOCX", bold = true, colorHex = "1E56A0"),
                    DocRun(" ngay trên điện thoại — hoàn toàn ngoại tuyến và bảo mật.")
                )
            ),
            DocBlock.Paragraph(3L, listOf(DocRun("Các định dạng hỗ trợ", bold = true)), headingLevel = 2),
            DocBlock.Paragraph(4L, listOf(DocRun("DOC, DOCX, RTF, TXT — xem định dạng đẹp, chỉnh sửa và tạo mới dễ dàng")), isBullet = true),
            DocBlock.Paragraph(5L, listOf(DocRun("PDF — phóng to/thu nhỏ mượt mà, chuyển trang nhanh, chế độ đọc ban đêm")), isBullet = true),
            DocBlock.Paragraph(6L, listOf(DocRun("XLS, XLSX, CSV — bảng tính nhiều trang tính kèm thanh xem ô đầy đủ")), isBullet = true),
            DocBlock.Paragraph(7L, listOf(DocRun("PPT, PPTX — xem thẻ slide hoặc trình chiếu toàn màn hình kèm ghi chú")), isBullet = true),
            DocBlock.Paragraph(8L, listOf(DocRun("IMG, AUD, VID — xem ảnh nét, phát nhạc và video tích hợp sẵn")), isBullet = true),
            DocBlock.Paragraph(9L, listOf(DocRun("Bảng tóm tắt tính năng", bold = true)), headingLevel = 2),
            DocBlock.Table(
                10L,
                rows = listOf(
                    listOf("Định dạng", "Xem", "Chỉnh sửa / Tạo mới"),
                    listOf("DOC / DOCX", "Có", "Có (Đậm, Nghiêng, Tiêu đề, Căn lề)"),
                    listOf("PDF", "Có", "Xuất / Chia sẻ"),
                    listOf("XLS / XLSX", "Có", "Xem nhiều sheet"),
                    listOf("PPT / PPTX", "Có", "Trình chiếu slide"),
                    listOf("IMG / AUD / VID", "Có", "Trình phát tích hợp")
                )
            ),
            DocBlock.Paragraph(
                11L,
                listOf(DocRun("Hãy nhấn nút Chỉnh sửa ở góc trên để thử sửa tài liệu này và lưu lại!", italic = true)),
                align = DocAlign.CENTER
            )
        )
        FileOutputStream(file).use { DocxEngine.write(blocks, "Hướng dẫn DocHub", it) }
        return file
    }

    private fun createWelcomeDoc(file: File): File {
        val blocks = listOf(
            DocBlock.Paragraph(1L, listOf(DocRun("Ghi chú công việc tuần này", bold = true)), headingLevel = 1),
            DocBlock.Paragraph(2L, listOf(DocRun("Bạn có thể chỉnh sửa tệp .DOC này trực tiếp, lưu lại thành .DOC hoặc chuyển sang .DOCX hiện đại bất cứ lúc nào."))),
            DocBlock.Paragraph(3L, listOf(DocRun("Danh sách việc cần làm", bold = true)), headingLevel = 2),
            DocBlock.Paragraph(4L, listOf(DocRun("Kiểm tra báo cáo tài chính trong tệp Ngân sách mẫu.xlsx")), isBullet = true),
            DocBlock.Paragraph(5L, listOf(DocRun("Xem lại nội dung thuyết trình Tổng quan dự án.pptx")), isBullet = true),
            DocBlock.Paragraph(6L, listOf(DocRun("Mở thêm tài liệu PDF, ảnh, nhạc hoặc video từ nút Mở tệp")), isBullet = true)
        )
        FileOutputStream(file).use { DocEngine.writeDocRtf(blocks, it) }
        return file
    }

    private fun createWelcomePdf(file: File): File {
        val pdf = PdfDocument()
        val cobalt = Color.rgb(30, 86, 160)
        val ink = Color.rgb(26, 29, 35)
        val muted = Color.rgb(90, 97, 110)
        val cardBg = Color.rgb(242, 245, 250)

        // Page 1
        val page1 = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c1 = page1.canvas
        val bgPaint = Paint().apply { color = cobalt }
        c1.drawRect(0f, 0f, 595f, 150f, bgPaint)

        val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 30f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 232, 250); textSize = 14f
        }
        c1.drawText("DocHub — Tài liệu mẫu PDF", 44f, 78f, whiteTitle)
        c1.drawText("Trình xem PDF tích hợp sẵn, mượt mà & sắc nét", 44f, 108f, whiteSub)

        val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cobalt; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 13.5f }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; textSize = 11.5f }

        c1.drawText("1. Điểm nổi bật", 44f, 204f, hPaint)
        c1.drawText("• Hiển thị nhanh trực tiếp bằng PdfRenderer gốc của Android.", 54f, 236f, bodyPaint)
        c1.drawText("• Hỗ trợ chụm hai ngón để phóng to, chạm đúp để xem chi tiết.", 54f, 262f, bodyPaint)
        c1.drawText("• Có chế độ đọc ban đêm (đảo màu) giúp dịu mắt khi đọc lâu.", 54f, 288f, bodyPaint)
        c1.drawText("• Không cần cấp quyền đọc toàn bộ bộ nhớ — an toàn tuyệt đối.", 54f, 314f, bodyPaint)

        val cardPaint = Paint().apply { color = cardBg }
        c1.drawRoundRect(44f, 360f, 551f, 470f, 14f, 14f, cardPaint)
        c1.drawText("Mẹo sử dụng nhanh", 66f, 396f, hPaint)
        c1.drawText("Nhấn vào số trang ở góc dưới màn hình PDF để nhảy nhanh đến", 66f, 424f, bodyPaint)
        c1.drawText("bất kỳ trang nào trong tài liệu dài.", 66f, 446f, bodyPaint)

        c1.drawText("Trang 1 / 2 • Tạo tự động bởi DocHub", 44f, 800f, mutedPaint)
        pdf.finishPage(page1)

        // Page 2
        val page2 = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 2).create())
        val c2 = page2.canvas
        c2.drawText("2. Quyền riêng tư & Hiệu năng", 44f, 80f, hPaint)
        c2.drawText("Mọi thao tác mở, chỉnh sửa DOC/DOCX, xem bảng tính và phát media", 44f, 114f, bodyPaint)
        c2.drawText("đều diễn ra trực tiếp trên thiết bị của bạn. Ứng dụng sử dụng trình", 44f, 138f, bodyPaint)
        c2.drawText("chọn tệp hệ thống (Storage Access Framework) để đảm bảo an toàn.", 44f, 162f, bodyPaint)

        c2.drawText("3. Chia sẻ & Xuất tệp", 44f, 224f, hPaint)
        c2.drawText("Bạn có thể chia sẻ mọi tài liệu hoặc xuất bản chỉnh sửa ra thư mục", 44f, 258f, bodyPaint)
        c2.drawText("bất kỳ trên máy chỉ với một chạm.", 44f, 282f, bodyPaint)
        c2.drawText("Trang 2 / 2 • Tạo tự động bởi DocHub", 44f, 800f, mutedPaint)
        pdf.finishPage(page2)

        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    private fun createSampleXlsx(file: File): File {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
        val wbRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
</Relationships>"""
        val workbook = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Chi tiêu" sheetId="1" r:id="rId1"/>
    <sheet name="Tổng kết" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""
        val sheet1 = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>
    <row r="1"><c r="A1" t="inlineStr"><is><t>Hạng mục</t></is></c><c r="B1" t="inlineStr"><is><t>Ngân sách (đ)</t></is></c><c r="C1" t="inlineStr"><is><t>Thực tế (đ)</t></is></c><c r="D1" t="inlineStr"><is><t>Trạng thái</t></is></c></row>
    <row r="2"><c r="A2" t="inlineStr"><is><t>Thuê nhà</t></is></c><c r="B2"><v>6000000</v></c><c r="C2"><v>6000000</v></c><c r="D2" t="inlineStr"><is><t>Đúng kế hoạch</t></is></c></row>
    <row r="3"><c r="A3" t="inlineStr"><is><t>Ăn uống</t></is></c><c r="B3"><v>3500000</v></c><c r="C3"><v>3200000</v></c><c r="D3" t="inlineStr"><is><t>Tiết kiệm</t></is></c></row>
    <row r="4"><c r="A4" t="inlineStr"><is><t>Đi lại</t></is></c><c r="B4"><v>800000</v></c><c r="C4"><v>750000</v></c><c r="D4" t="inlineStr"><is><t>Đúng kế hoạch</t></is></c></row>
    <row r="5"><c r="A5" t="inlineStr"><is><t>Điện nước &amp; Internet</t></is></c><c r="B5"><v>900000</v></c><c r="C5"><v>880000</v></c><c r="D5" t="inlineStr"><is><t>Ổn định</t></is></c></row>
    <row r="6"><c r="A6" t="inlineStr"><is><t>Giải trí</t></is></c><c r="B6"><v>1200000</v></c><c r="C6"><v>1050000</v></c><c r="D6" t="inlineStr"><is><t>Tiết kiệm</t></is></c></row>
    <row r="7"><c r="A7" t="inlineStr"><is><t>Tổng cộng</t></is></c><c r="B7"><v>12400000</v></c><c r="C7"><v>11880000</v></c><c r="D7" t="inlineStr"><is><t>Dư 520.000đ</t></is></c></row>
  </sheetData>
</worksheet>"""
        val sheet2 = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>
    <row r="1"><c r="A1" t="inlineStr"><is><t>Chỉ số</t></is></c><c r="B1" t="inlineStr"><is><t>Giá trị</t></is></c></row>
    <row r="2"><c r="A2" t="inlineStr"><is><t>Thu nhập tháng</t></is></c><c r="B2"><v>18000000</v></c></row>
    <row r="3"><c r="A3" t="inlineStr"><is><t>Tổng chi tiêu</t></is></c><c r="B3"><v>11880000</v></c></row>
    <row r="4"><c r="A4" t="inlineStr"><is><t>Tiết kiệm ròng</t></is></c><c r="B4"><v>6120000</v></c></row>
    <row r="5"><c r="A5" t="inlineStr"><is><t>Tỷ lệ tiết kiệm (%)</t></is></c><c r="B5"><v>34</v></c></row>
  </sheetData>
</worksheet>"""

        ZipOutputStream(FileOutputStream(file)).use { zos ->
            fun put(name: String, text: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put("[Content_Types].xml", contentTypes)
            put("_rels/.rels", rels)
            put("xl/_rels/workbook.xml.rels", wbRels)
            put("xl/workbook.xml", workbook)
            put("xl/worksheets/sheet1.xml", sheet1)
            put("xl/worksheets/sheet2.xml", sheet2)
        }
        return file
    }

    private fun createSamplePptx(file: File): File {
        fun slideXml(title: String, lines: List<String>): String {
            val bodyParas = lines.joinToString("") { line ->
                "<a:p><a:r><a:t>$line</a:t></a:r></a:p>"
            }
            return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
  xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <p:cSld><p:spTree>
    <p:sp><p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
      <p:txBody><a:p><a:r><a:t>$title</a:t></a:r></a:p></p:txBody>
    </p:sp>
    <p:sp><p:nvSpPr><p:nvPr><p:ph type="body"/></p:nvPr></p:nvSpPr>
      <p:txBody>$bodyParas</p:txBody>
    </p:sp>
  </p:spTree></p:cSld>
</p:sld>"""
        }

        val s1 = slideXml("Tổng quan DocHub", listOf("Trình xem &amp; chỉnh sửa tài liệu đa định dạng", "Nhẹ nhàng, nhanh chóng, hoạt động ngoại tuyến"))
        val s2 = slideXml("8 định dạng được hỗ trợ", listOf("Văn bản: DOC, DOCX, RTF, TXT (có chỉnh sửa &amp; tạo mới)", "Tài liệu &amp; Dữ liệu: PDF, XLS, XLSX, PPT, PPTX", "Đa phương tiện: Ảnh (IMG), Âm thanh (AUD), Video (VID)"))
        val s3 = slideXml("Bắt đầu ngay", listOf("Chạm 'Mở tệp' để chọn tài liệu từ máy", "Chạm 'Tạo mới' để soạn thảo ngay file DOC / DOCX", "Chạm biểu tượng trình chiếu góc trên để xem toàn màn hình"))
        val notes1 = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:notes xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Ghi chú diễn giả: Giới thiệu nhanh lợi ích của DocHub khi xử lý mọi tệp văn phòng ngay trên điện thoại.</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
</p:notes>"""
        val s1Rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide" Target="../notesSlides/notesSlide1.xml"/>
</Relationships>"""

        ZipOutputStream(FileOutputStream(file)).use { zos ->
            fun put(name: String, text: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            put("ppt/slides/slide1.xml", s1)
            put("ppt/slides/_rels/slide1.xml.rels", s1Rels)
            put("ppt/slides/slide2.xml", s2)
            put("ppt/slides/slide3.xml", s3)
            put("ppt/notesSlides/notesSlide1.xml", notes1)
        }
        return file
    }
}
