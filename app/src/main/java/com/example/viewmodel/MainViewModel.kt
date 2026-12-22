package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.DocDatabase
import com.example.data.local.DocEntity
import com.example.data.repository.DocRepository
import com.example.model.DocBlock
import com.example.model.FileCategory
import com.example.model.SortOption
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class PrintPreviewTarget(
    val doc: DocEntity,
    val overrideWordBlocks: List<DocBlock>? = null
)

data class HomeUiState(
    val allDocs: List<DocEntity> = emptyList(),
    val filteredDocs: List<DocEntity> = emptyList(),
    val selectedCategory: FileCategory? = null, // null = All
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val sortOption: SortOption = SortOption.RECENT,
    val isGridView: Boolean = false,
    val favoritesOnly: Boolean = false,
    val categoryCounts: Map<FileCategory, Int> = emptyMap(),
    val activeDoc: DocEntity? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val textScale: Float = 1f
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("dochub_prefs", Context.MODE_PRIVATE)

    val repository = DocRepository(
        context = application,
        docDao = DocDatabase.getInstance(application).docDao()
    )

    private val _selectedCategory = MutableStateFlow<FileCategory?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    private val _sortOption = MutableStateFlow(SortOption.RECENT)
    private val _isGridView = MutableStateFlow(false)
    private val _favoritesOnly = MutableStateFlow(false)
    private val _activeDoc = MutableStateFlow<DocEntity?>(null)
    private val _themeMode = MutableStateFlow(
        runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
    )
    private val _textScale = MutableStateFlow(prefs.getFloat("text_scale", 1f).coerceIn(0.8f, 1.5f))
    private val _snackbarMessage = MutableSharedFlow<String>()
    val snackbarMessage = _snackbarMessage.asSharedFlow()

    private val _pendingCreateInEditor = MutableStateFlow(false)
    val pendingCreateInEditor: StateFlow<Boolean> = _pendingCreateInEditor.asStateFlow()

    private val _printPreviewTarget = MutableStateFlow<PrintPreviewTarget?>(null)
    val printPreviewTarget: StateFlow<PrintPreviewTarget?> = _printPreviewTarget.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()
    val textScale: StateFlow<Float> = _textScale.asStateFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        repository.documentsFlow,
        _selectedCategory,
        _searchQuery,
        _isSearchActive,
        _sortOption,
        _isGridView,
        _favoritesOnly,
        _activeDoc,
        _themeMode,
        _textScale
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val docs = values[0] as List<DocEntity>
        val cat = values[1] as FileCategory?
        val query = values[2] as String
        val searchActive = values[3] as Boolean
        val sort = values[4] as SortOption
        val grid = values[5] as Boolean
        val favOnly = values[6] as Boolean
        val active = values[7] as DocEntity?
        val theme = values[8] as ThemeMode
        val scale = values[9] as Float

        val counts = FileCategory.entries.associateWith { c -> docs.count { it.category == c } }

        val filtered = docs.asSequence()
            .filter { if (favOnly) it.isFavorite else true }
            .filter { if (cat != null) it.category == cat else true }
            .filter {
                if (query.isBlank()) true
                else it.name.contains(query, ignoreCase = true) || it.extension.contains(query, ignoreCase = true)
            }
            .let { seq ->
                when (sort) {
                    SortOption.RECENT -> seq.sortedWith(compareByDescending<DocEntity> { it.isFavorite }.thenByDescending { it.lastOpened })
                    SortOption.NAME -> seq.sortedBy { it.name.lowercase() }
                    SortOption.SIZE -> seq.sortedByDescending { it.sizeBytes }
                    SortOption.TYPE -> seq.sortedWith(compareBy<DocEntity> { it.extension.lowercase() }.thenBy { it.name.lowercase() })
                }
            }
            .toList()

        HomeUiState(
            allDocs = docs,
            filteredDocs = filtered,
            selectedCategory = cat,
            searchQuery = query,
            isSearchActive = searchActive,
            sortOption = sort,
            isGridView = grid,
            favoritesOnly = favOnly,
            categoryCounts = counts,
            activeDoc = active,
            themeMode = theme,
            textScale = scale
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        viewModelScope.launch {
            repository.ensureStarterFilesSeeded()
        }
    }

    fun selectCategory(category: FileCategory?) {
        _selectedCategory.value = category
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) _searchQuery.value = ""
    }

    fun setSortOption(option: SortOption) {
        _sortOption.value = option
    }

    fun toggleGridView() {
        _isGridView.value = !_isGridView.value
    }

    fun toggleFavoritesFilter() {
        _favoritesOnly.value = !_favoritesOnly.value
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString("theme_mode", mode.name).apply()
    }

    fun toggleLightDark(isCurrentlyDark: Boolean) {
        setThemeMode(if (isCurrentlyDark) ThemeMode.LIGHT else ThemeMode.DARK)
    }

    fun setTextScale(scale: Float) {
        val clamped = scale.coerceIn(0.8f, 1.5f)
        _textScale.value = clamped
        prefs.edit().putFloat("text_scale", clamped).apply()
    }

    fun openDocument(doc: DocEntity, openInEditMode: Boolean = false) {
        _pendingCreateInEditor.value = openInEditMode
        _activeDoc.value = doc
        viewModelScope.launch {
            repository.touchLastOpened(doc)
        }
    }

    fun consumeEditModeFlag() {
        _pendingCreateInEditor.value = false
    }

    fun closeDocument() {
        _activeDoc.value = null
        _pendingCreateInEditor.value = false
    }

    fun openPrintPreview(doc: DocEntity, overrideWordBlocks: List<DocBlock>? = null) {
        if (doc.category == FileCategory.AUD || doc.category == FileCategory.VID) {
            showMessage("Tệp âm thanh/video không hỗ trợ in ra giấy")
            return
        }
        _printPreviewTarget.value = PrintPreviewTarget(doc, overrideWordBlocks)
    }

    fun closePrintPreview() {
        _printPreviewTarget.value = null
    }

    fun importAndOpen(uri: Uri) {
        viewModelScope.launch {
            val doc = repository.importUri(uri)
            if (doc != null) {
                openDocument(doc)
                _snackbarMessage.emit("Đã mở ${doc.name}")
            } else {
                _snackbarMessage.emit("Không thể mở tệp đã chọn")
            }
        }
    }

    fun createNewWordDoc(title: String, formatExt: String) {
        viewModelScope.launch {
            runCatching {
                repository.createNewDocument(title, formatExt)
            }.onSuccess { doc ->
                openDocument(doc, openInEditMode = true)
            }.onFailure {
                _snackbarMessage.emit("Không thể tạo tệp: ${it.message}")
            }
        }
    }

    fun renameDocument(doc: DocEntity, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(doc, newName)
            _snackbarMessage.emit("Đã đổi tên thành công")
        }
    }

    fun deleteDocument(doc: DocEntity) {
        viewModelScope.launch {
            repository.deleteDocument(doc)
            if (_activeDoc.value?.id == doc.id) _activeDoc.value = null
            _snackbarMessage.emit("Đã xóa ${doc.name}")
        }
    }

    fun toggleFavorite(doc: DocEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(doc)
        }
    }

    fun saveWordDocument(
        doc: DocEntity,
        blocks: List<DocBlock>,
        targetFormat: String = doc.extension,
        onSaved: (DocEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.saveWordDocument(doc, blocks, targetFormat)
            }.onSuccess { updated ->
                _activeDoc.value = updated
                onSaved(updated)
                val msg = if (!targetFormat.equals(doc.extension, true)) {
                    "Đã chuyển và lưu thành ${updated.name}"
                } else {
                    "Đã lưu ${updated.name}"
                }
                _snackbarMessage.emit(msg)
            }.onFailure {
                _snackbarMessage.emit("Lỗi lưu tệp: ${it.message}")
            }
        }
    }

    fun exportWordToUri(uri: Uri, blocks: List<DocBlock>, title: String, asDocx: Boolean) {
        viewModelScope.launch {
            runCatching {
                repository.exportBlocksToUri(uri, blocks, title, asDocx)
            }.onSuccess {
                _snackbarMessage.emit("Đã xuất tệp thành công")
            }.onFailure {
                _snackbarMessage.emit("Lỗi xuất tệp: ${it.message}")
            }
        }
    }

    fun shareDocument(doc: DocEntity, onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            runCatching {
                repository.createShareIntent(doc)
            }.onSuccess { intent ->
                onIntentReady(intent)
            }.onFailure {
                _snackbarMessage.emit("Không thể chia sẻ tệp này")
            }
        }
    }

    suspend fun loadBytes(doc: DocEntity): ByteArray = repository.readBytes(doc)

    suspend fun getSeekableFile(doc: DocEntity): File = repository.getSeekableFile(doc)

    fun showMessage(msg: String) {
        viewModelScope.launch { _snackbarMessage.emit(msg) }
    }
}
