package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.FileCategory
import com.example.ui.screens.AudioViewerScreen
import com.example.ui.screens.DocEditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageViewerScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.PresentationViewerScreen
import com.example.ui.screens.PrintPreviewScreen
import com.example.ui.screens.SpreadsheetViewerScreen
import com.example.ui.screens.VideoViewerScreen
import com.example.ui.theme.DocHubTheme
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val startInEditMode by viewModel.pendingCreateInEditor.collectAsStateWithLifecycle()
            val printTarget by viewModel.printPreviewTarget.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isCurrentlyDark = when (uiState.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            DocHubTheme(
                themeMode = uiState.themeMode,
                textScale = uiState.textScale
            ) {
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(Unit) {
                    viewModel.snackbarMessage.collect { message ->
                        snackbarHostState.showSnackbar(message)
                    }
                }

                // Zero-permission Storage Access Framework picker for all supported formats
                val documentPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) {
                        viewModel.importAndOpen(uri)
                    }
                }

                // Zero-permission Android Photo Picker for images & videos
                val mediaPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri: Uri? ->
                    if (uri != null) {
                        viewModel.importAndOpen(uri)
                    }
                }

                val shareDoc: (com.example.data.local.DocEntity) -> Unit = { doc ->
                    viewModel.shareDocument(doc) { shareIntent ->
                        runCatching {
                            startActivity(Intent.createChooser(shareIntent, "Chia sẻ ${doc.name}"))
                        }.onFailure {
                            viewModel.showMessage("Không tìm thấy ứng dụng để chia sẻ tệp.")
                        }
                    }
                }

                val activeDoc = uiState.activeDoc
                val currentPrint = printTarget

                when {
                    currentPrint != null -> PrintPreviewScreen(
                        doc = currentPrint.doc,
                        overrideWordBlocks = currentPrint.overrideWordBlocks,
                        initialTextScale = uiState.textScale,
                        isDarkTheme = isCurrentlyDark,
                        loadBytes = viewModel::loadBytes,
                        getSeekableFile = viewModel::getSeekableFile,
                        onBack = viewModel::closePrintPreview
                    )

                    activeDoc == null -> HomeScreen(
                        uiState = uiState,
                        snackbarHostState = snackbarHostState,
                        onSelectCategory = viewModel::selectCategory,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onToggleSearch = viewModel::setSearchActive,
                        onSelectSort = viewModel::setSortOption,
                        onToggleGridView = viewModel::toggleGridView,
                        onToggleFavoritesOnly = viewModel::toggleFavoritesFilter,
                        onToggleLightDark = viewModel::toggleLightDark,
                        onSelectThemeMode = viewModel::setThemeMode,
                        onChangeTextScale = viewModel::setTextScale,
                        onOpenDocumentPicker = {
                            documentPicker.launch(SUPPORTED_MIME_TYPES)
                        },
                        onOpenMediaPicker = {
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onCreateDoc = { title, formatExt ->
                            viewModel.createNewWordDoc(title, formatExt)
                        },
                        onOpenDoc = { doc ->
                            viewModel.openDocument(doc, openInEditMode = false)
                        },
                        onEditWordDoc = { doc ->
                            viewModel.openDocument(doc, openInEditMode = true)
                        },
                        onPrintPreview = { doc ->
                            viewModel.openPrintPreview(doc)
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onRenameDoc = viewModel::renameDocument,
                        onDeleteDoc = viewModel::deleteDocument,
                        onShareDoc = shareDoc,
                        loadBytes = viewModel::loadBytes,
                        getSeekableFile = viewModel::getSeekableFile
                    )

                    else -> when (activeDoc.category) {
                        FileCategory.DOC -> DocEditorScreen(
                            doc = activeDoc,
                            startInEditMode = startInEditMode,
                            appTextScale = uiState.textScale,
                            isDarkTheme = isCurrentlyDark,
                            onToggleTheme = { viewModel.toggleLightDark(isCurrentlyDark) },
                            onChangeTextScale = viewModel::setTextScale,
                            snackbarHostState = snackbarHostState,
                            loadBytes = viewModel::loadBytes,
                            onSave = { doc, blocks, targetFormat ->
                                viewModel.saveWordDocument(doc, blocks, targetFormat)
                            },
                            onExportToUri = viewModel::exportWordToUri,
                            onPrintPreview = { doc, liveBlocks ->
                                viewModel.openPrintPreview(doc, liveBlocks)
                            },
                            onShare = shareDoc,
                            onBack = viewModel::closeDocument,
                            onConsumeEditFlag = viewModel::consumeEditModeFlag
                        )
                        FileCategory.PDF -> PdfViewerScreen(
                            doc = activeDoc,
                            getSeekableFile = viewModel::getSeekableFile,
                            onPrintPreview = { viewModel.openPrintPreview(it) },
                            onShare = shareDoc,
                            onBack = viewModel::closeDocument
                        )
                        FileCategory.XLS -> SpreadsheetViewerScreen(
                            doc = activeDoc,
                            loadBytes = viewModel::loadBytes,
                            onPrintPreview = { viewModel.openPrintPreview(it) },
                            onShare = shareDoc,
                            onBack = viewModel::closeDocument
                        )
                        FileCategory.PPT -> PresentationViewerScreen(
                            doc = activeDoc,
                            loadBytes = viewModel::loadBytes,
                            onPrintPreview = { viewModel.openPrintPreview(it) },
                            onShare = shareDoc,
                            onBack = viewModel::closeDocument
                        )
                        FileCategory.IMG -> ImageViewerScreen(
                            doc = activeDoc,
                            onPrintPreview = { viewModel.openPrintPreview(it) },
                            onShare = shareDoc,
                            onBack = viewModel::closeDocument
                        )
                        FileCategory.AUD -> AudioViewerScreen(
                            doc = activeDoc,
                            getSeekableFile = viewModel::getSeekableFile,
                            onShare = shareDoc,
                            onBack = viewModel::closeDocument
                        )
                        FileCategory.VID -> VideoViewerScreen(
                            doc = activeDoc,
                            getSeekableFile = viewModel::getSeekableFile,
                            onShare = shareDoc,
                            onBack = viewModel::closeDocument
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                viewModel.importAndOpen(uri)
            }
        }
    }

    companion object {
        private val SUPPORTED_MIME_TYPES = arrayOf(
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/rtf",
            "text/plain",
            "application/pdf",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/csv",
            "text/tab-separated-values",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "image/*",
            "audio/*",
            "video/*"
        )
    }
}
