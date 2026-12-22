package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.DocEntity
import com.example.engine.DocEngine
import com.example.engine.PresentationEngine
import com.example.engine.SpreadsheetEngine
import com.example.model.DocBlock
import com.example.model.FileCategory
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed class FilePreviewData {
    data object Loading : FilePreviewData()
    data class Word(val format: String, val excerpt: String, val wordCount: Int, val blockCount: Int) : FilePreviewData()
    data class Pdf(val pageBitmap: Bitmap, val totalPages: Int) : FilePreviewData()
    data class Spreadsheet(val format: String, val sheetCount: Int, val totalRows: Int, val sampleRows: List<List<String>>) : FilePreviewData()
    data class Presentation(val format: String, val slideCount: Int, val firstTitle: String, val firstLines: List<String>) : FilePreviewData()
    data class Image(val model: Any) : FilePreviewData()
    data class Media(val durationMs: Int, val detailLine: String, val art: Bitmap?) : FilePreviewData()
    data class Error(val message: String) : FilePreviewData()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilePreviewSheet(
    doc: DocEntity,
    loadBytes: suspend (DocEntity) -> ByteArray,
    getSeekableFile: suspend (DocEntity) -> File,
    onDismiss: () -> Unit,
    onOpenFull: (DocEntity) -> Unit,
    onEditWord: (DocEntity) -> Unit,
    onPrintPreview: (DocEntity) -> Unit,
    onShare: (DocEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var previewData by remember(doc.id) { mutableStateOf<FilePreviewData>(FilePreviewData.Loading) }

    LaunchedEffect(doc.id) {
        previewData = runCatching {
            when (doc.category) {
                FileCategory.DOC -> {
                    val bytes = loadBytes(doc)
                    withContext(Dispatchers.Default) {
                        val parsed = DocEngine.readAnyWordFile(bytes, doc.extension)
                        val lines = parsed.blocks.take(8).mapNotNull { block ->
                            when (block) {
                                is DocBlock.Paragraph -> block.plainText.takeIf { it.isNotBlank() }?.let { txt ->
                                    if (block.isBullet) "• $txt" else txt
                                }
                                is DocBlock.Table -> block.rows.firstOrNull()?.joinToString(" | ")
                            }
                        }
                        val fullText = parsed.toEditableText().trim()
                        val words = if (fullText.isEmpty()) 0 else fullText.split(Regex("\\s+")).size
                        FilePreviewData.Word(
                            format = parsed.sourceFormat,
                            excerpt = lines.joinToString("\n\n").ifBlank { "(Tài liệu chưa có nội dung)" }.take(900),
                            wordCount = words,
                            blockCount = parsed.blocks.size
                        )
                    }
                }
                FileCategory.PDF -> {
                    val file = getSeekableFile(doc)
                    withContext(Dispatchers.IO) {
                        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                        val renderer = PdfRenderer(pfd)
                        val count = renderer.pageCount
                        val page = renderer.openPage(0)
                        val targetW = 720
                        val scale = targetW.toFloat() / page.width.coerceAtLeast(1)
                        val targetH = (page.height * scale).toInt().coerceIn(240, 1200)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        renderer.close()
                        pfd.close()
                        FilePreviewData.Pdf(bmp, count)
                    }
                }
                FileCategory.XLS -> {
                    val bytes = loadBytes(doc)
                    withContext(Dispatchers.Default) {
                        val sheet = SpreadsheetEngine.read(bytes, doc.extension)
                        val first = sheet.sheets.firstOrNull()
                        val sample = first?.rows?.take(5)?.map { it.take(3) } ?: emptyList()
                        FilePreviewData.Spreadsheet(
                            format = sheet.sourceFormat,
                            sheetCount = sheet.sheets.size,
                            totalRows = first?.rows?.size ?: 0,
                            sampleRows = sample
                        )
                    }
                }
                FileCategory.PPT -> {
                    val bytes = loadBytes(doc)
                    withContext(Dispatchers.Default) {
                        val pres = PresentationEngine.read(bytes, doc.extension)
                        val first = pres.slides.firstOrNull()
                        FilePreviewData.Presentation(
                            format = pres.sourceFormat,
                            slideCount = pres.slides.size,
                            firstTitle = first?.title ?: "(Không có tiêu đề)",
                            firstLines = first?.bodyLines?.take(4) ?: emptyList()
                        )
                    }
                }
                FileCategory.IMG -> {
                    val model: Any = if (doc.isInternal) File(doc.uriString) else Uri.parse(doc.uriString)
                    FilePreviewData.Image(model)
                }
                FileCategory.AUD, FileCategory.VID -> {
                    val file = getSeekableFile(doc)
                    withContext(Dispatchers.IO) {
                        val r = MediaMetadataRetriever()
                        var dur = 0
                        var artist: String? = null
                        var w: String? = null
                        var h: String? = null
                        var art: Bitmap? = null
                        runCatching {
                            r.setDataSource(file.absolutePath)
                            dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
                            artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                            w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                            h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                            if (doc.category == FileCategory.AUD) {
                                r.embeddedPicture?.let { art = BitmapFactory.decodeByteArray(it, 0, it.size) }
                            } else {
                                art = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            }
                        }
                        runCatching { r.release() }
                        val detail = when {
                            w != null && h != null -> "Độ phân giải: ${w}×$h"
                            !artist.isNullOrBlank() -> "Nghệ sĩ: $artist"
                            else -> "Định dạng: ${doc.extension.uppercase()}"
                        }
                        FilePreviewData.Media(dur, detail, art)
                    }
                }
            }
        }.getOrElse {
            FilePreviewData.Error(it.message ?: "Không thể tạo bản xem trước cho tệp này.")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("file_preview_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FileTypeBadge(category = doc.category, extension = doc.extension, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${FormatUtils.formatFileSize(doc.sizeBytes)} • Cập nhật ${FormatUtils.formatRelativeTime(doc.lastModified)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng xem trước")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Preview Body
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 320.dp)
            ) {
                when (val data = previewData) {
                    is FilePreviewData.Loading -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                    }
                    is FilePreviewData.Error -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = data.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is FilePreviewData.Word -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${data.format} • ${data.wordCount} từ",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = data.excerpt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    is FilePreviewData.Pdf -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(8.dp),
                            shadowElevation = 2.dp
                        ) {
                            Image(
                                bitmap = data.pageBitmap.asImageBitmap(),
                                contentDescription = "Xem trước trang 1 PDF",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 250.dp)
                            )
                        }
                        Text(
                            text = "Trang 1 / ${data.totalPages}",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is FilePreviewData.Spreadsheet -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${data.format} • ${data.sheetCount} trang tính • ${data.totalRows} dòng",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        ) {
                            data.sampleRows.forEachIndexed { rIdx, row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (rIdx == 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                            else MaterialTheme.colorScheme.surface
                                        )
                                ) {
                                    row.forEach { cell ->
                                        Text(
                                            text = cell,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                if (rIdx < data.sampleRows.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                    is FilePreviewData.Presentation -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${data.format} • ${data.slideCount} slide (Slide 1)",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = data.firstTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        data.firstLines.forEach { line ->
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    is FilePreviewData.Image -> AsyncImage(
                        model = data.model,
                        contentDescription = doc.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 280.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    is FilePreviewData.Media -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val art = data.art
                        if (art != null) {
                            Image(
                                bitmap = art.asImageBitmap(),
                                contentDescription = "Ảnh thu nhỏ",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            FileTypeBadge(category = doc.category, extension = doc.extension, size = 64.dp)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (data.durationMs > 0) "Thời lượng: ${FormatUtils.formatDurationMs(data.durationMs)}"
                                else "Tệp đa phương tiện",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMono
                            )
                            Text(
                                text = data.detailLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onDismiss(); onOpenFull(doc) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("preview_open_full_button")
                ) {
                    Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Mở xem")
                }
                if (doc.isEditableWord) {
                    OutlinedButton(
                        onClick = { onDismiss(); onEditWord(doc) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preview_edit_button")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Chỉnh sửa")
                    }
                }
                if (doc.category != FileCategory.AUD && doc.category != FileCategory.VID) {
                    IconButton(
                        onClick = { onDismiss(); onPrintPreview(doc) },
                        modifier = Modifier.testTag("preview_print_button")
                    ) {
                        Icon(
                            Icons.Outlined.Print,
                            contentDescription = "Xem trước khi in",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(
                    onClick = { onShare(doc) },
                    modifier = Modifier.testTag("preview_share_button")
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Chia sẻ")
                }
            }
        }
    }
}
