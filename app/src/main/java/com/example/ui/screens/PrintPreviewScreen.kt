package com.example.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DocEntity
import com.example.engine.DocEngine
import com.example.engine.PageMargin
import com.example.engine.PaperSize
import com.example.engine.PresentationEngine
import com.example.engine.PrintEngine
import com.example.engine.PrintSettings
import com.example.engine.SpreadsheetEngine
import com.example.model.DocBlock
import com.example.model.FileCategory
import com.example.ui.components.ErrorViewerState
import com.example.ui.components.LoadingViewerState
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintPreviewScreen(
    doc: DocEntity,
    overrideWordBlocks: List<DocBlock>? = null,
    initialTextScale: Float = 1f,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    loadBytes: suspend (DocEntity) -> ByteArray,
    getSeekableFile: suspend (DocEntity) -> File,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val darkTheme = isDarkTheme

    var settings by remember {
        mutableStateOf(
            PrintSettings(
                paperSize = PaperSize.A4,
                landscape = doc.category == FileCategory.XLS,
                margin = PageMargin.NORMAL,
                grayscale = false,
                showPageNumbers = true,
                showHeaderTitle = true,
                fontScale = initialTextScale.coerceIn(0.8f, 1.4f)
            )
        )
    }
    var showSettingsPanel by remember { mutableStateOf(true) }
    var isBuilding by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var previewPdfFile by remember { mutableStateOf<File?>(null) }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    val renderMutex = remember { Mutex() }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val listState = rememberLazyListState()
    val currentPageIndex by remember { derivedStateOf { listState.firstVisibleItemIndex } }

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val pdf = previewPdfFile
        if (uri != null && pdf != null && pdf.exists()) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            FileInputStream(pdf).use { input -> input.copyTo(out) }
                        } ?: error("Không thể ghi tệp PDF.")
                    }
                }.onSuccess {
                    snackbarHostState.showSnackbar("Đã lưu bản in PDF thành công")
                }.onFailure {
                    snackbarHostState.showSnackbar("Lỗi xuất PDF: ${it.message}")
                }
            }
        }
    }

    // Regenerate preview PDF whenever document or print settings change
    LaunchedEffect(doc.id, overrideWordBlocks, settings) {
        isBuilding = true
        errorMsg = null
        val oldRenderer = renderer
        val oldPfd = pfd
        renderer = null
        pfd = null
        runCatching { oldRenderer?.close() }
        runCatching { oldPfd?.close() }

        runCatching {
            val outFile = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "print_preview").apply { if (!exists()) mkdirs() }
                File(dir, "preview_${doc.id}_${System.currentTimeMillis()}.pdf")
            }
            val title = doc.name.substringBeforeLast('.')

            when (doc.category) {
                FileCategory.DOC -> {
                    val blocks = overrideWordBlocks ?: run {
                        val bytes = loadBytes(doc)
                        withContext(Dispatchers.Default) {
                            DocEngine.readAnyWordFile(bytes, doc.extension).blocks
                        }
                    }
                    withContext(Dispatchers.IO) {
                        PrintEngine.generateWordPdf(blocks, title, settings, outFile)
                    }
                }
                FileCategory.PDF -> {
                    val source = getSeekableFile(doc)
                    withContext(Dispatchers.IO) { source.copyTo(outFile, overwrite = true) }
                }
                FileCategory.XLS -> {
                    val bytes = loadBytes(doc)
                    val parsed = withContext(Dispatchers.Default) {
                        SpreadsheetEngine.read(bytes, doc.extension)
                    }
                    withContext(Dispatchers.IO) {
                        PrintEngine.generateSpreadsheetPdf(parsed, title, settings, outFile)
                    }
                }
                FileCategory.PPT -> {
                    val bytes = loadBytes(doc)
                    val parsed = withContext(Dispatchers.Default) {
                        PresentationEngine.read(bytes, doc.extension)
                    }
                    withContext(Dispatchers.IO) {
                        PrintEngine.generatePresentationPdf(parsed, title, settings, outFile)
                    }
                }
                FileCategory.IMG -> {
                    val imgFile = getSeekableFile(doc)
                    withContext(Dispatchers.IO) {
                        PrintEngine.generateImagePdf(imgFile, title, settings, outFile)
                    }
                }
                else -> error("Định dạng âm thanh/video không hỗ trợ in ra giấy.")
            }

            withContext(Dispatchers.IO) {
                val newPfd = ParcelFileDescriptor.open(outFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val newRenderer = PdfRenderer(newPfd)
                Triple(outFile, newPfd, newRenderer)
            }
        }.onSuccess { (file, newPfd, newRenderer) ->
            previewPdfFile = file
            pfd = newPfd
            renderer = newRenderer
            pageCount = newRenderer.pageCount
            isBuilding = false
        }.onFailure { err ->
            errorMsg = err.message ?: "Không thể dựng bản xem trước khi in."
            isBuilding = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching {
                File(context.cacheDir, "print_preview").deleteRecursively()
            }
        }
    }

    // Visual grayscale filter for native PDF files (DOC/XLS/PPT/IMG already baked into PDF)
    val grayscaleFilter = remember {
        ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }
        )
    }
    val deskColor = if (darkTheme) Color(0xFF20232A) else Color(0xFFDFE3E8)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = deskColor,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("print_preview_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Xem trước khi in",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(doc.name.substringBeforeLast('.'))
                                if (pageCount > 0) append(" • $pageCount trang")
                                append(" • ${settings.paperSize.label}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (zoomScale > 1.05f) {
                        IconButton(onClick = { zoomScale = 1f; offsetX = 0f; offsetY = 0f }) {
                            Icon(Icons.Rounded.FitScreen, contentDescription = "Vừa màn hình")
                        }
                    }
                    IconButton(
                        onClick = {
                            exportPdfLauncher.launch("${doc.name.substringBeforeLast('.')}_in.pdf")
                        },
                        enabled = previewPdfFile != null && !isBuilding,
                        modifier = Modifier.testTag("print_export_pdf")
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = "Lưu thành PDF")
                    }
                    IconButton(
                        onClick = { showSettingsPanel = !showSettingsPanel },
                        modifier = Modifier.testTag("print_toggle_settings")
                    ) {
                        Icon(
                            Icons.Outlined.Tune,
                            contentDescription = "Cài đặt trang in",
                            tint = if (showSettingsPanel) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.navigationBarsPadding()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(visible = showSettingsPanel && doc.category == FileCategory.PDF) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = settings.grayscale,
                                    onClick = { settings = settings.copy(grayscale = !settings.grayscale) },
                                    leadingIcon = if (settings.grayscale) {
                                        { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }
                                    } else null,
                                    label = { Text("Xem đen trắng") }
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                    AnimatedVisibility(visible = showSettingsPanel && doc.category != FileCategory.PDF) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Row 1: Paper Size, Orientation, Grayscale, Header/Footer
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PaperSize.entries.forEach { size ->
                                    FilterChip(
                                        selected = settings.paperSize == size,
                                        onClick = { settings = settings.copy(paperSize = size) },
                                        label = { Text(size.label, fontFamily = JetBrainsMono) }
                                    )
                                }
                                FilterChip(
                                    selected = settings.landscape,
                                    onClick = { settings = settings.copy(landscape = !settings.landscape) },
                                    label = { Text(if (settings.landscape) "Khổ ngang" else "Khổ dọc") }
                                )
                                FilterChip(
                                    selected = settings.grayscale,
                                    onClick = { settings = settings.copy(grayscale = !settings.grayscale) },
                                    leadingIcon = if (settings.grayscale) {
                                        { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) }
                                    } else null,
                                    label = { Text("Đen trắng") }
                                )
                                FilterChip(
                                    selected = settings.showPageNumbers,
                                    onClick = { settings = settings.copy(showPageNumbers = !settings.showPageNumbers) },
                                    label = { Text("Số trang") }
                                )
                                FilterChip(
                                    selected = settings.showHeaderTitle,
                                    onClick = { settings = settings.copy(showHeaderTitle = !settings.showHeaderTitle) },
                                    label = { Text("Tiêu đề đầu trang") }
                                )
                            }

                            // Row 2: Margins & Print Font Scale
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PageMargin.entries.forEach { m ->
                                    FilterChip(
                                        selected = settings.margin == m,
                                        onClick = { settings = settings.copy(margin = m) },
                                        label = { Text("Lề: ${m.label}") }
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 4.dp)
                                ) {
                                    Text(
                                        text = "Cỡ chữ:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    IconButton(
                                        onClick = {
                                            settings = settings.copy(
                                                fontScale = (settings.fontScale - 0.1f).coerceAtLeast(0.75f)
                                            )
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Giảm cỡ chữ in")
                                    }
                                    Text(
                                        text = "${(settings.fontScale * 100).toInt()}%",
                                        fontFamily = JetBrainsMono,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    IconButton(
                                        onClick = {
                                            settings = settings.copy(
                                                fontScale = (settings.fontScale + 0.1f).coerceAtMost(1.45f)
                                            )
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Tăng cỡ chữ in")
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                    // Action row: Page indicator + Print button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (pageCount > 0) "Trang ${currentPageIndex + 1} / $pageCount" else "Đang tính trang...",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMono
                            )
                            Text(
                                text = "${settings.paperSize.label} • ${if (settings.landscape) "Ngang" else "Dọc"} • ${if (settings.grayscale) "Đen trắng" else "Màu"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                val file = previewPdfFile
                                val activity = context as? Activity
                                if (file != null && activity != null) {
                                    PrintEngine.sendPdfToPrintManager(
                                        activity = activity,
                                        pdfFile = file,
                                        jobName = doc.name.substringBeforeLast('.'),
                                        settings = settings
                                    )
                                }
                            },
                            enabled = previewPdfFile != null && !isBuilding,
                            modifier = Modifier.testTag("print_now_button")
                        ) {
                            Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("In ngay", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            when {
                isBuilding -> LoadingViewerState("Đang dàn trang xem trước khi in...")
                errorMsg != null -> ErrorViewerState(errorMsg!!, onBack)
                renderer == null || pageCount == 0 -> ErrorViewerState("Không có trang nào để in.", onBack)
                else -> {
                    val activeRenderer = renderer!!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomScale > 1.2f) {
                                            zoomScale = 1f; offsetX = 0f; offsetY = 0f
                                        } else zoomScale = 2.0f
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val next = (zoomScale * zoom).coerceIn(1f, 3.5f)
                                    zoomScale = next
                                    if (next > 1f) {
                                        offsetX = (offsetX + pan.x).coerceIn(-600f, 600f)
                                        offsetY = (offsetY + pan.y).coerceIn(-800f, 800f)
                                    } else {
                                        offsetX = 0f; offsetY = 0f
                                    }
                                }
                            }
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            userScrollEnabled = zoomScale <= 1.05f,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = offsetX
                                    translationY = offsetY
                                }
                        ) {
                            items(pageCount, key = { "$it-${settings.hashCode()}" }) { pageIdx ->
                                PrintPaperSheetItem(
                                    renderer = activeRenderer,
                                    pageIndex = pageIdx,
                                    totalPages = pageCount,
                                    mutex = renderMutex,
                                    applyGrayscale = doc.category == FileCategory.PDF && settings.grayscale,
                                    grayscaleFilter = grayscaleFilter
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrintPaperSheetItem(
    renderer: PdfRenderer,
    pageIndex: Int,
    totalPages: Int,
    mutex: Mutex,
    applyGrayscale: Boolean,
    grayscaleFilter: ColorFilter
) {
    var bitmap by remember(renderer, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var aspect by remember(renderer, pageIndex) { mutableFloatStateOf(0.707f) }

    LaunchedEffect(renderer, pageIndex) {
        val result = withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    val page = renderer.openPage(pageIndex)
                    val targetW = 1100
                    val ratio = page.width.toFloat() / page.height.coerceAtLeast(1)
                    val targetH = (targetW / ratio).toInt().coerceIn(220, 2600)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    page.close()
                    bmp to ratio
                }.getOrNull()
            }
        }
        if (result != null) {
            bitmap = result.first
            aspect = result.second
        }
    }

    DisposableEffect(renderer, pageIndex) {
        onDispose { bitmap = null }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(3.dp),
            shadowElevation = 8.dp,
            border = BorderStroke(0.5.dp, Color(0xFFD0D4DC)),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect.coerceIn(0.45f, 2.0f))
        ) {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Bản in trang ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    colorFilter = if (applyGrayscale) grayscaleFilter else null,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                }
            }
        }
        Text(
            text = "Tờ ${pageIndex + 1} / $totalPages",
            fontFamily = JetBrainsMono,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
