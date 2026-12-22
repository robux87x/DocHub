package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DocEntity
import com.example.engine.DocEngine
import com.example.engine.DocxEngine
import com.example.model.DocAlign
import com.example.model.DocBlock
import com.example.model.ParsedWordDocument
import com.example.ui.components.ErrorViewerState
import com.example.ui.components.LoadingViewerState
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.PlusJakartaSans
import com.example.ui.theme.SourceSerif4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocEditorScreen(
    doc: DocEntity,
    startInEditMode: Boolean,
    appTextScale: Float,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onChangeTextScale: (Float) -> Unit,
    snackbarHostState: SnackbarHostState,
    loadBytes: suspend (DocEntity) -> ByteArray,
    onSave: (DocEntity, List<DocBlock>, String) -> Unit,
    onExportToUri: (android.net.Uri, List<DocBlock>, String, Boolean) -> Unit,
    onPrintPreview: (DocEntity, List<DocBlock>) -> Unit,
    onShare: (DocEntity) -> Unit,
    onBack: () -> Unit,
    onConsumeEditFlag: () -> Unit
) {
    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var errorMsg by remember(doc.id) { mutableStateOf<String?>(null) }
    var parsedDoc by remember(doc.id) { mutableStateOf<ParsedWordDocument?>(null) }

    var isEditMode by remember(doc.id) { mutableStateOf(startInEditMode) }
    var useSerifFont by remember { mutableStateOf(false) }
    val fontScale = appTextScale
    var defaultAlign by remember { mutableStateOf(DocAlign.LEFT) }

    var editorValue by remember(doc.id) { mutableStateOf(TextFieldValue("")) }
    var savedTextSnapshot by remember(doc.id) { mutableStateOf("") }
    var hasUnsavedChanges by remember(doc.id) { mutableStateOf(false) }
    val undoStack = remember(doc.id) { mutableStateListOf<String>() }
    val redoStack = remember(doc.id) { mutableStateListOf<String>() }

    var showMenu by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showFindDialog by remember { mutableStateOf(false) }
    val exportDocxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        )
    ) { uri ->
        if (uri != null) {
            val blocks = DocxEngine.blocksFromPlainEditorText(editorValue.text, defaultAlign)
            onExportToUri(uri, blocks, doc.name.substringBeforeLast('.'), true)
        }
    }
    val exportDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/msword")
    ) { uri ->
        if (uri != null) {
            val blocks = DocxEngine.blocksFromPlainEditorText(editorValue.text, defaultAlign)
            onExportToUri(uri, blocks, doc.name.substringBeforeLast('.'), false)
        }
    }

    LaunchedEffect(doc.id) {
        isLoading = true
        errorMsg = null
        runCatching {
            val bytes = loadBytes(doc)
            DocEngine.readAnyWordFile(bytes, doc.extension)
        }.onSuccess { parsed ->
            parsedDoc = parsed
            val initial = parsed.toEditableText()
            editorValue = TextFieldValue(initial, TextRange(initial.length))
            savedTextSnapshot = initial
            hasUnsavedChanges = false
            isLoading = false
            if (startInEditMode) onConsumeEditFlag()
        }.onFailure { err ->
            errorMsg = err.message ?: "Tệp không hợp lệ hoặc bị hỏng."
            isLoading = false
        }
    }

    val liveWordCount by remember {
        derivedStateOf {
            val t = editorValue.text.trim()
            if (t.isEmpty()) 0 else t.split(Regex("\\s+")).size
        }
    }

    val handleBack: () -> Unit = {
        if (hasUnsavedChanges) showDiscardDialog = true else onBack()
    }
    BackHandler(onBack = handleBack)

    fun saveNow(targetExt: String = doc.extension) {
        val currentText = editorValue.text
        val blocks = DocxEngine.blocksFromPlainEditorText(currentText, defaultAlign)
        onSave(doc, blocks, targetExt)
        savedTextSnapshot = currentText
        hasUnsavedChanges = false
        parsedDoc = ParsedWordDocument(
            blocks = blocks,
            sourceFormat = targetExt.uppercase()
        )
    }

    fun applyTextMutation(newValue: TextFieldValue) {
        if (newValue.text != editorValue.text) {
            undoStack.add(editorValue.text)
            if (undoStack.size > 40) undoStack.removeAt(0)
            redoStack.clear()
            hasUnsavedChanges = newValue.text != savedTextSnapshot
        }
        editorValue = newValue
    }

    fun wrapSelection(prefix: String, suffix: String = prefix) {
        val sel = editorValue.selection
        val text = editorValue.text
        val start = sel.min.coerceIn(0, text.length)
        val end = sel.max.coerceIn(0, text.length)
        val selected = text.substring(start, end)
        val replacement = "$prefix$selected$suffix"
        val newText = text.replaceRange(start, end, replacement)
        val newCursor = if (start == end) start + prefix.length else start + replacement.length
        applyTextMutation(TextFieldValue(newText, TextRange(newCursor)))
    }

    fun toggleLinePrefix(prefix: String) {
        val text = editorValue.text
        val cursor = editorValue.selection.start.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val cleaned = line
            .removePrefix("### ")
            .removePrefix("## ")
            .removePrefix("# ")
            .removePrefix("• ")
        val newLine = if (line.startsWith(prefix)) cleaned else "$prefix$cleaned"
        val newText = text.replaceRange(lineStart, lineEnd, newLine)
        val delta = newLine.length - line.length
        applyTextMutation(TextFieldValue(newText, TextRange((cursor + delta).coerceIn(0, newText.length))))
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = handleBack, modifier = Modifier.testTag("editor_back_button")) {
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = parsedDoc?.sourceFormat ?: doc.extension.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMono,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (hasUnsavedChanges) {
                                Text(
                                    text = "• Chưa lưu",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                },
                actions = {
                    // Prominent Preview / Edit pill button
                    Surface(
                        onClick = {
                            if (isEditMode) {
                                parsedDoc = ParsedWordDocument(
                                    blocks = DocxEngine.blocksFromPlainEditorText(editorValue.text, defaultAlign),
                                    sourceFormat = parsedDoc?.sourceFormat ?: doc.extension.uppercase(),
                                    isLegacyBinaryDoc = parsedDoc?.isLegacyBinaryDoc ?: false,
                                    warningMessage = parsedDoc?.warningMessage
                                )
                            }
                            isEditMode = !isEditMode
                        },
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(end = 4.dp)
                            .testTag("toggle_edit_mode_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Outlined.Visibility else Icons.Outlined.Edit,
                                contentDescription = if (isEditMode) "Xem trước" else "Chỉnh sửa",
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isEditMode) "Xem trước" else "Sửa",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    // Save button
                    IconButton(
                        onClick = { saveNow(doc.extension) },
                        enabled = !isLoading && errorMsg == null,
                        modifier = Modifier.testTag("save_doc_button")
                    ) {
                        Icon(
                            imageVector = if (hasUnsavedChanges) Icons.Rounded.Save else Icons.Outlined.Save,
                            contentDescription = "Lưu tài liệu",
                            tint = if (hasUnsavedChanges) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Direct Print Preview button
                    IconButton(
                        onClick = {
                            val liveBlocks = DocxEngine.blocksFromPlainEditorText(editorValue.text, defaultAlign)
                            onPrintPreview(doc, liveBlocks)
                        },
                        enabled = !isLoading && errorMsg == null,
                        modifier = Modifier.testTag("editor_print_preview_button")
                    ) {
                        Icon(
                            Icons.Outlined.Print,
                            contentDescription = "Xem trước khi in",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("editor_more_menu")
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Thêm tùy chọn")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Xem trước khi in...") },
                                leadingIcon = { Icon(Icons.Outlined.Print, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val liveBlocks = DocxEngine.blocksFromPlainEditorText(editorValue.text, defaultAlign)
                                    onPrintPreview(doc, liveBlocks)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Lưu thành .DOCX (khuyên dùng)") },
                                leadingIcon = { Icon(Icons.Outlined.Save, contentDescription = null) },
                                onClick = { showMenu = false; saveNow("docx") }
                            )
                            DropdownMenuItem(
                                text = { Text("Lưu thành .DOC") },
                                leadingIcon = { Icon(Icons.Outlined.Save, contentDescription = null) },
                                onClick = { showMenu = false; saveNow("doc") }
                            )
                            DropdownMenuItem(
                                text = { Text("Xuất .DOCX ra thiết bị...") },
                                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    exportDocxLauncher.launch("${doc.name.substringBeforeLast('.')}.docx")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Xuất .DOC ra thiết bị...") },
                                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    exportDocLauncher.launch("${doc.name.substringBeforeLast('.')}.doc")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Tìm & Thay thế") },
                                leadingIcon = { Icon(Icons.Outlined.FindReplace, contentDescription = null) },
                                onClick = { showMenu = false; showFindDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isDarkTheme) "Chuyển giao diện sáng" else "Chuyển giao diện tối") },
                                onClick = { showMenu = false; onToggleTheme() }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Chia sẻ tệp") },
                                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                onClick = { showMenu = false; onShare(doc) }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (!isLoading && errorMsg == null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    if (isEditMode) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Rich formatting toolbar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        if (undoStack.isNotEmpty()) {
                                            redoStack.add(editorValue.text)
                                            val prev = undoStack.removeAt(undoStack.lastIndex)
                                            editorValue = TextFieldValue(prev, TextRange(prev.length))
                                            hasUnsavedChanges = prev != savedTextSnapshot
                                        }
                                    },
                                    enabled = undoStack.isNotEmpty()
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Hoàn tác")
                                }
                                IconButton(
                                    onClick = {
                                        if (redoStack.isNotEmpty()) {
                                            undoStack.add(editorValue.text)
                                            val next = redoStack.removeAt(redoStack.lastIndex)
                                            editorValue = TextFieldValue(next, TextRange(next.length))
                                            hasUnsavedChanges = next != savedTextSnapshot
                                        }
                                    },
                                    enabled = redoStack.isNotEmpty()
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Làm lại")
                                }
                                VerticalToolbarDivider()
                                TextButton(onClick = { toggleLinePrefix("# ") }) {
                                    Text("H1", fontWeight = FontWeight.Bold, fontFamily = JetBrainsMono)
                                }
                                TextButton(onClick = { toggleLinePrefix("## ") }) {
                                    Text("H2", fontWeight = FontWeight.Bold, fontFamily = JetBrainsMono)
                                }
                                IconButton(onClick = { wrapSelection("**") }) {
                                    Icon(Icons.Rounded.FormatBold, contentDescription = "In đậm")
                                }
                                IconButton(onClick = { wrapSelection("*") }) {
                                    Icon(Icons.Rounded.FormatItalic, contentDescription = "In nghiêng")
                                }
                                IconButton(onClick = { wrapSelection("__") }) {
                                    Icon(Icons.Rounded.FormatUnderlined, contentDescription = "Gạch chân")
                                }
                                IconButton(onClick = { toggleLinePrefix("• ") }) {
                                    Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "Danh sách")
                                }
                                VerticalToolbarDivider()
                                IconButton(onClick = { defaultAlign = DocAlign.LEFT }) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.FormatAlignLeft,
                                        contentDescription = "Căn trái",
                                        tint = if (defaultAlign == DocAlign.LEFT) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { defaultAlign = DocAlign.CENTER }) {
                                    Icon(
                                        Icons.Rounded.FormatAlignCenter,
                                        contentDescription = "Căn giữa",
                                        tint = if (defaultAlign == DocAlign.CENTER) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { defaultAlign = DocAlign.RIGHT }) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.FormatAlignRight,
                                        contentDescription = "Căn phải",
                                        tint = if (defaultAlign == DocAlign.RIGHT) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                VerticalToolbarDivider()
                                IconButton(
                                    onClick = { onChangeTextScale((fontScale - 0.1f).coerceAtLeast(0.8f)) }
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Giảm cỡ chữ")
                                }
                                Text(
                                    text = "${(fontScale * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMono
                                )
                                IconButton(
                                    onClick = { onChangeTextScale((fontScale + 0.1f).coerceAtMost(1.5f)) }
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Tăng cỡ chữ")
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "$liveWordCount từ • ${editorValue.text.length} ký tự",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMono,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Chạm Save để lưu .${doc.extension.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        // Reader bottom bar: font family & size controls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = { useSerifFont = !useSerifFont }) {
                                Text(
                                    text = if (useSerifFont) "Serif (Sách)" else "Sans (Hiện đại)",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onChangeTextScale((fontScale - 0.1f).coerceAtLeast(0.8f)) }
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Giảm cỡ chữ")
                                }
                                Text(
                                    text = "${(fontScale * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMono
                                )
                                IconButton(
                                    onClick = { onChangeTextScale((fontScale + 0.1f).coerceAtMost(1.5f)) }
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Tăng cỡ chữ")
                                }
                            }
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
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                isLoading -> LoadingViewerState("Đang mở tài liệu văn bản...")
                errorMsg != null -> ErrorViewerState(errorMsg!!, onBack)
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                    ) {
                        // Warning banner for legacy binary .DOC files
                        AnimatedVisibility(visible = parsedDoc?.warningMessage != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = parsedDoc?.warningMessage ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }

                        if (isEditMode) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp)
                            ) {
                                BasicTextField(
                                    value = editorValue,
                                    onValueChange = { applyTextMutation(it) },
                                    textStyle = TextStyle(
                                        fontFamily = if (useSerifFont) SourceSerif4 else PlusJakartaSans,
                                        fontSize = (16f * fontScale).sp,
                                        lineHeight = (25f * fontScale).sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = when (defaultAlign) {
                                            DocAlign.CENTER -> TextAlign.Center
                                            DocAlign.RIGHT -> TextAlign.End
                                            DocAlign.JUSTIFY -> TextAlign.Justify
                                            DocAlign.LEFT -> TextAlign.Start
                                        }
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(20.dp)
                                        .testTag("doc_text_editor"),
                                    decorationBox = { innerTextField ->
                                        if (editorValue.text.isEmpty()) {
                                            Text(
                                                text = "Bắt đầu nhập nội dung văn bản tại đây...\n\nMẹo: dùng # cho tiêu đề, ## cho mục nhỏ, • cho danh sách.",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                style = MaterialTheme.typography.bodyLarge
                                            )
                                        }
                                        innerTextField()
                                    }
                                )
                            }
                        } else {
                            // Styled Document Reader Paper Surface
                            val blocks = parsedDoc?.blocks ?: emptyList()
                            val fontFamily = if (useSerifFont) SourceSerif4 else PlusJakartaSans
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp)
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    item { Spacer(Modifier.height(14.dp)) }
                                    items(blocks) { block ->
                                        when (block) {
                                            is DocBlock.Paragraph -> {
                                                val baseSize = when (block.headingLevel) {
                                                    1 -> 24f
                                                    2 -> 19f
                                                    3 -> 17f
                                                    else -> 15.5f
                                                } * fontScale
                                                val baseColor = if (block.headingLevel == 1) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurface
                                                val annotated = buildAnnotatedString {
                                                    if (block.isBullet) {
                                                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary))
                                                        append("•  ")
                                                        pop()
                                                    }
                                                    for (run in block.runs) {
                                                        val runColor = run.colorHex?.let { hex ->
                                                            runCatching { Color(android.graphics.Color.parseColor("#${hex.trimStart('#')}")) }.getOrNull()
                                                        } ?: baseColor
                                                        pushStyle(
                                                            SpanStyle(
                                                                fontWeight = if (run.bold || block.headingLevel > 0) FontWeight.Bold else FontWeight.Normal,
                                                                fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                                                                textDecoration = if (run.underline) TextDecoration.Underline else TextDecoration.None,
                                                                color = runColor,
                                                                fontSize = (run.sizeSp?.let { it * fontScale } ?: baseSize).sp
                                                            )
                                                        )
                                                        append(run.text)
                                                        pop()
                                                    }
                                                }
                                                Text(
                                                    text = annotated,
                                                    fontFamily = fontFamily,
                                                    lineHeight = (baseSize * 1.5f).sp,
                                                    textAlign = when (block.align) {
                                                        DocAlign.CENTER -> TextAlign.Center
                                                        DocAlign.RIGHT -> TextAlign.End
                                                        DocAlign.JUSTIFY -> TextAlign.Justify
                                                        DocAlign.LEFT -> TextAlign.Start
                                                    },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(
                                                            top = if (block.headingLevel == 1) 6.dp else if (block.headingLevel == 2) 10.dp else 0.dp,
                                                            start = if (block.isBullet) 8.dp else 0.dp
                                                        )
                                                )
                                            }
                                            is DocBlock.Table -> {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState())
                                                        .padding(vertical = 6.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                                ) {
                                                    Column {
                                                        block.rows.forEachIndexed { rIdx, row ->
                                                            Row(
                                                                modifier = Modifier.background(
                                                                    if (rIdx == 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                                    else if (rIdx % 2 == 1) MaterialTheme.colorScheme.surface
                                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                                )
                                                            ) {
                                                                row.forEach { cell ->
                                                                    Text(
                                                                        text = cell,
                                                                        style = MaterialTheme.typography.bodySmall.copy(
                                                                            fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                                                            fontFamily = fontFamily,
                                                                            fontSize = (13f * fontScale).sp
                                                                        ),
                                                                        modifier = Modifier
                                                                            .widthIn(min = 100.dp, max = 220.dp)
                                                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                                                    )
                                                                }
                                                            }
                                                            if (rIdx < block.rows.lastIndex) {
                                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    item { Spacer(Modifier.height(36.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Lưu thay đổi?") },
            text = { Text("Bạn có nội dung chưa lưu trong \"${doc.name}\". Bạn muốn lưu trước khi thoát không?") },
            confirmButton = {
                Button(onClick = {
                    showDiscardDialog = false
                    saveNow(doc.extension)
                    onBack()
                }) {
                    Text("Lưu & thoát")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showDiscardDialog = false; onBack() }) {
                        Text("Bỏ qua")
                    }
                    TextButton(onClick = { showDiscardDialog = false }) {
                        Text("Hủy")
                    }
                }
            }
        )
    }

    if (showFindDialog) {
        FindAndReplaceDialog(
            onDismiss = { showFindDialog = false },
            onReplaceAll = { find, replace ->
                if (find.isNotEmpty()) {
                    val updated = editorValue.text.replace(find, replace, ignoreCase = true)
                    if (updated != editorValue.text) {
                        applyTextMutation(TextFieldValue(updated, TextRange(0)))
                        isEditMode = true
                    }
                }
                showFindDialog = false
            }
        )
    }
}

@Composable
private fun VerticalToolbarDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(22.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun FindAndReplaceDialog(
    onDismiss: () -> Unit,
    onReplaceAll: (find: String, replace: String) -> Unit
) {
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tìm & Thay thế") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = find,
                    onValueChange = { find = it },
                    label = { Text("Từ cần tìm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = replace,
                    onValueChange = { replace = it },
                    label = { Text("Thay thế bằng") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onReplaceAll(find, replace) },
                enabled = find.isNotEmpty()
            ) {
                Text("Thay tất cả")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Đóng") }
        }
    )
}
