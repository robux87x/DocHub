package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.DocEntity
import com.example.model.FileCategory
import com.example.model.SortOption
import com.example.ui.components.CreateWordDocDialog
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.DisplaySettingsDialog
import com.example.ui.components.FilePreviewSheet
import com.example.ui.components.FileTypeBadge
import com.example.ui.components.FormatUtils
import com.example.ui.components.RenameDocDialog
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.HomeUiState
import java.io.File

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    snackbarHostState: SnackbarHostState,
    onSelectCategory: (FileCategory?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onToggleGridView: () -> Unit,
    onToggleFavoritesOnly: () -> Unit,
    onToggleLightDark: (Boolean) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onChangeTextScale: (Float) -> Unit,
    onOpenDocumentPicker: () -> Unit,
    onOpenMediaPicker: () -> Unit,
    onCreateDoc: (title: String, formatExt: String) -> Unit,
    onOpenDoc: (DocEntity) -> Unit,
    onEditWordDoc: (DocEntity) -> Unit,
    onPrintPreview: (DocEntity) -> Unit,
    onToggleFavorite: (DocEntity) -> Unit,
    onRenameDoc: (DocEntity, String) -> Unit,
    onDeleteDoc: (DocEntity) -> Unit,
    onShareDoc: (DocEntity) -> Unit,
    loadBytes: suspend (DocEntity) -> ByteArray,
    getSeekableFile: suspend (DocEntity) -> File
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var createInitialFormat by remember { mutableStateOf("docx") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showDisplaySettings by remember { mutableStateOf(false) }
    var previewTarget by remember { mutableStateOf<DocEntity?>(null) }
    var renameTarget by remember { mutableStateOf<DocEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<DocEntity?>(null) }

    val systemDark = isSystemInDarkTheme()
    val isCurrentlyDark = when (uiState.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    createInitialFormat = "docx"
                    showCreateDialog = true
                },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Tạo mới") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("fab_create_doc")
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.82f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DocHub",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${uiState.allDocs.size} tệp",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    // 1-tap Light/Dark Theme toggle
                    IconButton(
                        onClick = { onToggleLightDark(isCurrentlyDark) },
                        modifier = Modifier.testTag("toggle_theme_button")
                    ) {
                        Icon(
                            imageVector = if (isCurrentlyDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = if (isCurrentlyDark) "Chuyển giao diện sáng" else "Chuyển giao diện tối"
                        )
                    }

                    // Text Size & Display Settings button
                    IconButton(
                        onClick = { showDisplaySettings = true },
                        modifier = Modifier.testTag("open_display_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatSize,
                            contentDescription = "Cỡ chữ & giao diện"
                        )
                    }

                    IconButton(
                        onClick = { onToggleSearch(!uiState.isSearchActive) },
                        modifier = Modifier.testTag("toggle_search_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isSearchActive) Icons.Rounded.Close else Icons.Outlined.Search,
                            contentDescription = "Tìm kiếm"
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("sort_menu_button")
                        ) {
                            Icon(Icons.Rounded.Sort, contentDescription = "Sắp xếp & hiển thị")
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            fontWeight = if (uiState.sortOption == option) FontWeight.Bold else FontWeight.Normal,
                                            color = if (uiState.sortOption == option) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        onSelectSort(option)
                                        showSortMenu = false
                                    }
                                )
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            DropdownMenuItem(
                                text = { Text(if (uiState.isGridView) "Xem dạng danh sách" else "Xem dạng lưới") },
                                leadingIcon = {
                                    Icon(
                                        if (uiState.isGridView) Icons.Outlined.ViewAgenda else Icons.Outlined.GridView,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    onToggleGridView()
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Cài đặt giao diện & cỡ chữ") },
                                leadingIcon = { Icon(Icons.Rounded.FormatSize, contentDescription = null) },
                                onClick = {
                                    showSortMenu = false
                                    showDisplaySettings = true
                                }
                            )
                        }
                    }
                }

                // Expandable Search Bar
                AnimatedVisibility(visible = uiState.isSearchActive) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Tìm tên hoặc đuôi tệp (.docx, .pdf...)") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Xóa từ khóa")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("search_input")
                    )
                }

                // Quick Actions Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        title = "Mở tệp",
                        subtitle = "Tất cả định dạng",
                        icon = Icons.Outlined.FolderOpen,
                        isPrimary = false,
                        onClick = onOpenDocumentPicker,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_open_file")
                    )
                    QuickActionTile(
                        title = "Tạo DOCX",
                        subtitle = "Chuẩn Word",
                        icon = Icons.Outlined.NoteAdd,
                        isPrimary = true,
                        onClick = {
                            createInitialFormat = "docx"
                            showCreateDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_create_docx")
                    )
                    QuickActionTile(
                        title = "Tạo DOC",
                        subtitle = "Văn bản cũ",
                        icon = Icons.Outlined.Description,
                        isPrimary = false,
                        onClick = {
                            createInitialFormat = "doc"
                            showCreateDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_create_doc")
                    )
                }

                // Category Filter Chips
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = uiState.selectedCategory == null && !uiState.favoritesOnly,
                            onClick = {
                                onSelectCategory(null)
                                if (uiState.favoritesOnly) onToggleFavoritesOnly()
                            },
                            label = { Text("Tất cả (${uiState.allDocs.size})") },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("filter_all")
                        )
                    }
                    item {
                        FilterChip(
                            selected = uiState.favoritesOnly,
                            onClick = onToggleFavoritesOnly,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (uiState.favoritesOnly) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                                    contentDescription = null,
                                    tint = if (uiState.favoritesOnly) AmberAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Yêu thích") },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("filter_favorites")
                        )
                    }
                    items(FileCategory.entries) { category ->
                        val count = uiState.categoryCounts[category] ?: 0
                        val selected = uiState.selectedCategory == category
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCategory(if (selected) null else category) },
                            label = {
                                Text(
                                    text = if (count > 0) "${category.shortBadge} ($count)" else category.shortBadge,
                                    fontFamily = JetBrainsMono,
                                    fontSize = 12.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = category.containerColor(isCurrentlyDark),
                                selectedLabelColor = category.accentColor(isCurrentlyDark)
                            ),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("filter_${category.name.lowercase()}")
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = onOpenMediaPicker,
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Chọn Ảnh/Video") },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.testTag("pick_media_chip")
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Document Content Area
                if (uiState.filteredDocs.isEmpty()) {
                    EmptyLibraryView(
                        isFiltered = uiState.selectedCategory != null || uiState.searchQuery.isNotBlank() || uiState.favoritesOnly,
                        onClearFilters = {
                            onSelectCategory(null)
                            onSearchQueryChange("")
                            if (uiState.favoritesOnly) onToggleFavoritesOnly()
                        },
                        onOpenFile = onOpenDocumentPicker,
                        onCreateDocx = {
                            createInitialFormat = "docx"
                            showCreateDialog = true
                        }
                    )
                } else if (uiState.isGridView) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(uiState.filteredDocs, key = { it.id }) { doc ->
                            DocGridCard(
                                doc = doc,
                                onClick = { onOpenDoc(doc) },
                                onPreview = { previewTarget = doc },
                                onPrintPreview = { onPrintPreview(doc) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onShare = { onShareDoc(doc) },
                                onRename = { renameTarget = doc },
                                onDelete = { deleteTarget = doc }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(uiState.filteredDocs, key = { it.id }) { doc ->
                            DocListRow(
                                doc = doc,
                                onClick = { onOpenDoc(doc) },
                                onPreview = { previewTarget = doc },
                                onPrintPreview = { onPrintPreview(doc) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onShare = { onShareDoc(doc) },
                                onRename = { renameTarget = doc },
                                onDelete = { deleteTarget = doc }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDisplaySettings) {
        DisplaySettingsDialog(
            themeMode = uiState.themeMode,
            textScale = uiState.textScale,
            onSelectTheme = onSelectThemeMode,
            onChangeTextScale = onChangeTextScale,
            onDismiss = { showDisplaySettings = false }
        )
    }

    previewTarget?.let { target ->
        FilePreviewSheet(
            doc = target,
            loadBytes = loadBytes,
            getSeekableFile = getSeekableFile,
            onDismiss = { previewTarget = null },
            onOpenFull = { onOpenDoc(it) },
            onEditWord = { onEditWordDoc(it) },
            onPrintPreview = { onPrintPreview(it) },
            onShare = onShareDoc
        )
    }

    if (showCreateDialog) {
        CreateWordDocDialog(
            initialFormat = createInitialFormat,
            onDismiss = { showCreateDialog = false },
            onCreate = { title, ext ->
                showCreateDialog = false
                onCreateDoc(title, ext)
            }
        )
    }

    renameTarget?.let { target ->
        RenameDocDialog(
            currentName = target.name,
            extension = target.extension,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                onRenameDoc(target, newName)
            }
        )
    }

    deleteTarget?.let { target ->
        DeleteConfirmDialog(
            fileName = target.name,
            isInternal = target.isInternal,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                onDeleteDoc(target)
            }
        )
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val contentColor = if (isPrimary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (isPrimary) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
    val border = if (isPrimary) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = containerColor,
        contentColor = contentColor,
        border = border,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = if (isPrimary) 2.dp else 0.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isPrimary) contentColor else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DocListRow(
    doc: DocEntity,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onPrintPreview: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("doc_item_${doc.id}"),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileTypeBadge(category = doc.category, extension = doc.extension, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = doc.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (doc.isFavorite) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "Yêu thích",
                            tint = AmberAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = FormatUtils.formatFileSize(doc.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        text = FormatUtils.formatRelativeTime(doc.lastOpened),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Explicit File Preview Button
            IconButton(
                onClick = onPreview,
                modifier = Modifier.testTag("doc_preview_${doc.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Visibility,
                    contentDescription = "Xem trước tệp",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("doc_menu_${doc.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Tùy chọn",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DocOverflowMenu(
                    expanded = menuExpanded,
                    isFavorite = doc.isFavorite,
                    canPrint = doc.category != FileCategory.AUD && doc.category != FileCategory.VID,
                    onDismiss = { menuExpanded = false },
                    onPreview = onPreview,
                    onPrintPreview = onPrintPreview,
                    onToggleFavorite = onToggleFavorite,
                    onShare = onShare,
                    onRename = onRename,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun DocGridCard(
    doc: DocEntity,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onPrintPreview: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                FileTypeBadge(category = doc.category, extension = doc.extension, size = 46.dp)
                Row {
                    IconButton(onClick = onPreview) {
                        Icon(
                            Icons.Outlined.Visibility,
                            contentDescription = "Xem trước tệp",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Tùy chọn",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DocOverflowMenu(
                            expanded = menuExpanded,
                            isFavorite = doc.isFavorite,
                            canPrint = doc.category != FileCategory.AUD && doc.category != FileCategory.VID,
                            onDismiss = { menuExpanded = false },
                            onPreview = onPreview,
                            onPrintPreview = onPrintPreview,
                            onToggleFavorite = onToggleFavorite,
                            onShare = onShare,
                            onRename = onRename,
                            onDelete = onDelete
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = doc.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                minLines = 2
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = FormatUtils.formatFileSize(doc.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (doc.isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "Yêu thích",
                        tint = AmberAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DocOverflowMenu(
    expanded: Boolean,
    isFavorite: Boolean,
    canPrint: Boolean,
    onDismiss: () -> Unit,
    onPreview: () -> Unit,
    onPrintPreview: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Xem trước nhanh") },
            leadingIcon = {
                Icon(
                    Icons.Outlined.Visibility,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            onClick = { onDismiss(); onPreview() }
        )
        if (canPrint) {
            DropdownMenuItem(
                text = { Text("Xem trước khi in") },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Print,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = { onDismiss(); onPrintPreview() }
            )
        }
        DropdownMenuItem(
            text = { Text(if (isFavorite) "Bỏ yêu thích" else "Đánh dấu yêu thích") },
            leadingIcon = {
                Icon(
                    if (isFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                    contentDescription = null,
                    tint = if (isFavorite) AmberAccent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            onClick = { onDismiss(); onToggleFavorite() }
        )
        DropdownMenuItem(
            text = { Text("Chia sẻ") },
            leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
            onClick = { onDismiss(); onShare() }
        )
        DropdownMenuItem(
            text = { Text("Đổi tên") },
            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
            onClick = { onDismiss(); onRename() }
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        DropdownMenuItem(
            text = { Text("Xóa", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
private fun EmptyLibraryView(
    isFiltered: Boolean,
    onClearFilters: () -> Unit,
    onOpenFile: () -> Unit,
    onCreateDocx: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.img_empty_docs),
            contentDescription = "Minh họa thư viện tài liệu trống",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(170.dp)
                .clip(RoundedCornerShape(20.dp))
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = if (isFiltered) "Không tìm thấy tệp phù hợp" else "Thư viện đang trống",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isFiltered) "Hãy thử đổi bộ lọc hoặc từ khóa tìm kiếm."
            else "Mở tệp DOC, PDF, XLS, PPT, ảnh, âm thanh, video hoặc tạo văn bản mới ngay.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        if (isFiltered) {
            OutlinedButton(onClick = onClearFilters) {
                Text("Xem tất cả tệp")
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onOpenFile) {
                    Text("Mở tệp")
                }
                Button(onClick = onCreateDocx) {
                    Text("Tạo DOCX")
                }
            }
        }
    }
}
