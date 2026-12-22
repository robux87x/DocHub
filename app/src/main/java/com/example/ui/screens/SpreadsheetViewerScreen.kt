package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.DocEntity
import com.example.engine.SpreadsheetEngine
import com.example.model.ParsedSpreadsheet
import com.example.ui.components.ErrorViewerState
import com.example.ui.components.LoadingViewerState
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpreadsheetViewerScreen(
    doc: DocEntity,
    loadBytes: suspend (DocEntity) -> ByteArray,
    onPrintPreview: (DocEntity) -> Unit,
    onShare: (DocEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var errorMsg by remember(doc.id) { mutableStateOf<String?>(null) }
    var spreadsheet by remember(doc.id) { mutableStateOf<ParsedSpreadsheet?>(null) }
    var selectedSheetIdx by remember(doc.id) { mutableIntStateOf(0) }
    var selectedCell by remember(doc.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(doc.id) {
        isLoading = true
        errorMsg = null
        runCatching {
            val bytes = loadBytes(doc)
            withContext(Dispatchers.Default) {
                SpreadsheetEngine.read(bytes, doc.extension)
            }
        }.onSuccess { parsed ->
            spreadsheet = parsed
            selectedSheetIdx = 0
            selectedCell = if (parsed.sheets.firstOrNull()?.rows?.isNotEmpty() == true) 0 to 0 else null
            isLoading = false
        }.onFailure { err ->
            errorMsg = err.message ?: "Không thể đọc tệp bảng tính."
            isLoading = false
        }
    }

    val currentSheet = spreadsheet?.sheets?.getOrNull(selectedSheetIdx)
    val cellRefLabel = selectedCell?.let { (r, c) -> "${SpreadsheetEngine.columnLabel(c)}${r + 1}" } ?: "—"
    val cellValue = selectedCell?.let { (r, c) -> currentSheet?.rows?.getOrNull(r)?.getOrNull(c) } ?: ""

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("xls_back_button")) {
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
                        Text(
                            text = "${spreadsheet?.sourceFormat ?: doc.extension.uppercase()} • ${currentSheet?.rows?.size ?: 0} dòng",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(
                            if (showSearch) Icons.Rounded.Close else Icons.Outlined.Search,
                            contentDescription = "Tìm trong bảng"
                        )
                    }
                    IconButton(
                        onClick = { onPrintPreview(doc) },
                        modifier = Modifier.testTag("xls_print_preview_button")
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = "Xem trước khi in")
                    }
                    IconButton(onClick = { onShare(doc) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Chia sẻ")
                    }
                }
            )
        },
        bottomBar = {
            val sheets = spreadsheet?.sheets ?: emptyList()
            if (sheets.size > 1) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(sheets) { idx, sheet ->
                            FilterChip(
                                selected = idx == selectedSheetIdx,
                                onClick = {
                                    selectedSheetIdx = idx
                                    selectedCell = if (sheet.rows.isNotEmpty()) 0 to 0 else null
                                },
                                label = { Text(sheet.name) },
                                modifier = Modifier.testTag("sheet_tab_$idx")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Tìm giá trị trong bảng tính...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            when {
                isLoading -> LoadingViewerState("Đang đọc dữ liệu bảng tính...")
                errorMsg != null -> ErrorViewerState(errorMsg!!, onBack)
                currentSheet == null || currentSheet.rows.isEmpty() -> {
                    ErrorViewerState("Trang tính này không có dữ liệu.", onBack)
                }
                else -> {
                    // Excel-style Formula Bar showing active cell reference and full value
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = cellRefLabel,
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = cellValue.ifBlank { "(Trống)" },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (cellValue.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    val hScroll = rememberScrollState()
                    val colCount = currentSheet.maxColumns.coerceAtLeast(1)
                    val colWidth = 128.dp
                    val rowIdxWidth = 44.dp

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(hScroll)
                    ) {
                        // Sticky Column Header Row
                        Row(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(rowIdxWidth)
                                    .height(34.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("", fontSize = 11.sp)
                            }
                            for (c in 0 until colCount) {
                                Box(
                                    modifier = Modifier
                                        .width(colWidth)
                                        .height(34.dp)
                                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = SpreadsheetEngine.columnLabel(c),
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Rows
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            itemsIndexed(currentSheet.rows) { rIdx, row ->
                                Row(
                                    modifier = Modifier.background(
                                        if (rIdx == 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                        else if (rIdx % 2 == 1) MaterialTheme.colorScheme.surface
                                        else MaterialTheme.colorScheme.background
                                    )
                                ) {
                                    // Row number header
                                    Box(
                                        modifier = Modifier
                                            .width(rowIdxWidth)
                                            .height(40.dp)
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${rIdx + 1}",
                                            fontFamily = JetBrainsMono,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    for (cIdx in 0 until colCount) {
                                        val txt = row.getOrElse(cIdx) { "" }
                                        val isSelected = selectedCell == (rIdx to cIdx)
                                        val isMatch = searchQuery.isNotBlank() && txt.contains(searchQuery, ignoreCase = true)
                                        val cellBg = when {
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                            isMatch -> MaterialTheme.colorScheme.secondaryContainer
                                            else -> MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                                        }
                                        val borderColor = if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                        Box(
                                            modifier = Modifier
                                                .width(colWidth)
                                                .height(40.dp)
                                                .background(cellBg)
                                                .border(if (isSelected) 1.5.dp else 0.5.dp, borderColor)
                                                .clickable { selectedCell = rIdx to cIdx }
                                                .padding(horizontal = 8.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            Text(
                                                text = txt,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = if (rIdx == 0 || isMatch) FontWeight.SemiBold else FontWeight.Normal
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
