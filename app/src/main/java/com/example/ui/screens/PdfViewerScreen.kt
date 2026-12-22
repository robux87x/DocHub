package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DocEntity
import com.example.ui.components.ErrorViewerState
import com.example.ui.components.LoadingViewerState
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    doc: DocEntity,
    getSeekableFile: suspend (DocEntity) -> File,
    onPrintPreview: (DocEntity) -> Unit,
    onShare: (DocEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var errorMsg by remember(doc.id) { mutableStateOf<String?>(null) }
    var pageCount by remember(doc.id) { mutableIntStateOf(0) }
    var renderer by remember(doc.id) { mutableStateOf<PdfRenderer?>(null) }
    var descriptor by remember(doc.id) { mutableStateOf<ParcelFileDescriptor?>(null) }
    val renderMutex = remember(doc.id) { Mutex() }

    var invertColors by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showJumpDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val currentPageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }

    LaunchedEffect(doc.id) {
        isLoading = true
        errorMsg = null
        runCatching {
            val file = getSeekableFile(doc)
            withContext(Dispatchers.IO) {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val r = PdfRenderer(pfd)
                pfd to r
            }
        }.onSuccess { (pfd, r) ->
            descriptor = pfd
            renderer = r
            pageCount = r.pageCount
            isLoading = false
        }.onFailure { err ->
            errorMsg = err.message ?: "Tệp PDF bị lỗi hoặc có mật khẩu bảo vệ."
            isLoading = false
        }
    }

    DisposableEffect(doc.id) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
        }
    }

    val invertColorFilter = remember {
        ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = if (invertColors) Color(0xFF0E1014) else MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = doc.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (pageCount > 0) {
                            Text(
                                text = "PDF • $pageCount trang",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMono,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (scale > 1.05f) {
                        IconButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) {
                            Icon(Icons.Rounded.FitScreen, contentDescription = "Vừa màn hình")
                        }
                    }
                    IconButton(
                        onClick = { invertColors = !invertColors },
                        modifier = Modifier.testTag("pdf_invert_toggle")
                    ) {
                        Icon(
                            if (invertColors) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = "Chế độ đọc ban đêm"
                        )
                    }
                    IconButton(
                        onClick = { onPrintPreview(doc) },
                        modifier = Modifier.testTag("pdf_print_preview_button")
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = "Xem trước khi in")
                    }
                    IconButton(onClick = { onShare(doc) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Chia sẻ")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                isLoading -> LoadingViewerState("Đang kết xuất trang PDF...")
                errorMsg != null -> ErrorViewerState(errorMsg!!, onBack)
                pageCount == 0 -> ErrorViewerState("Tệp PDF không có trang nào.", onBack)
                else -> {
                    val activeRenderer = renderer
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (scale > 1.2f) {
                                            scale = 1f; offsetX = 0f; offsetY = 0f
                                        } else {
                                            scale = 2.2f
                                        }
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    scale = newScale
                                    if (newScale > 1f) {
                                        offsetX = (offsetX + pan.x).coerceIn(-600f * (newScale - 1f), 600f * (newScale - 1f))
                                        offsetY = (offsetY + pan.y).coerceIn(-800f * (newScale - 1f), 800f * (newScale - 1f))
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            }
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            userScrollEnabled = scale <= 1.05f,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                }
                        ) {
                            items(pageCount, key = { it }) { pageIdx ->
                                if (activeRenderer != null) {
                                    PdfPageItem(
                                        renderer = activeRenderer,
                                        pageIndex = pageIdx,
                                        mutex = renderMutex,
                                        colorFilter = if (invertColors) invertColorFilter else null
                                    )
                                }
                            }
                        }

                        // Floating page indicator pill (clickable to jump)
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            tonalElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 16.dp)
                                .clickable { showJumpDialog = true }
                                .testTag("pdf_page_pill")
                        ) {
                            Text(
                                text = "Trang ${currentPageIndex + 1} / $pageCount",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = JetBrainsMono,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showJumpDialog && pageCount > 0) {
        var pageInput by remember { mutableStateOf((currentPageIndex + 1).toString()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Đi đến trang") },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { s -> pageInput = s.filter { it.isDigit() } },
                    label = { Text("Số trang (1–$pageCount)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = (pageInput.toIntOrNull() ?: 1).coerceIn(1, pageCount) - 1
                    showJumpDialog = false
                    scope.launch { listState.animateScrollToItem(target) }
                }) { Text("Chuyển") }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("Hủy") }
            }
        )
    }
}

@Composable
private fun PdfPageItem(
    renderer: PdfRenderer,
    pageIndex: Int,
    mutex: Mutex,
    colorFilter: ColorFilter?
) {
    var bitmap by remember(renderer, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var aspect by remember(renderer, pageIndex) { mutableFloatStateOf(0.707f) }

    LaunchedEffect(renderer, pageIndex) {
        val rendered = withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    val page = renderer.openPage(pageIndex)
                    val targetWidth = 1240
                    val scaleFactor = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                    val targetHeight = (page.height * scaleFactor).toInt().coerceIn(200, 3200)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val ratio = page.width.toFloat() / page.height.coerceAtLeast(1)
                    page.close()
                    bmp to ratio
                }.getOrNull()
            }
        }
        if (rendered != null) {
            bitmap = rendered.first
            aspect = rendered.second
        }
    }

    DisposableEffect(renderer, pageIndex) {
        onDispose { bitmap = null }
    }

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(10.dp),
        shadowElevation = 2.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect.coerceIn(0.4f, 2.2f))
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Trang PDF ${pageIndex + 1}",
                contentScale = ContentScale.FillBounds,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }
        }
    }
}
