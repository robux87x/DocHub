package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.local.DocDao
import com.example.data.local.DocEntity
import com.example.engine.DocEngine
import com.example.engine.DocxEngine
import com.example.engine.StarterFilesGenerator
import com.example.model.DocBlock
import com.example.model.FileCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class DocRepository(
    private val context: Context,
    private val docDao: DocDao
) {
    private val prefs = context.getSharedPreferences("dochub_prefs", Context.MODE_PRIVATE)
    val internalDocsDir: File = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }
    private val shareCacheDir: File = File(context.cacheDir, "shared").apply { if (!exists()) mkdirs() }

    val documentsFlow: Flow<List<DocEntity>> = docDao.observeAll()

    suspend fun ensureStarterFilesSeeded() = withContext(Dispatchers.IO) {
        if (prefs.getBoolean("starter_seeded_v1", false)) return@withContext
        val files = StarterFilesGenerator.generateWelcomeFiles(internalDocsDir)
        val now = System.currentTimeMillis()
        files.forEachIndexed { idx, file ->
            val ext = file.extension.lowercase()
            val cat = FileCategory.fromExtension(ext) ?: FileCategory.DOC
            docDao.upsert(
                DocEntity(
                    name = file.name,
                    extension = ext,
                    categoryName = cat.name,
                    mimeType = mimeForExtension(ext),
                    uriString = file.absolutePath,
                    isInternal = true,
                    sizeBytes = file.length(),
                    lastModified = file.lastModified(),
                    lastOpened = now - idx * 1000L
                )
            )
        }
        prefs.edit().putBoolean("starter_seeded_v1", true).apply()
    }

    suspend fun createNewDocument(rawTitle: String, formatExt: String): DocEntity = withContext(Dispatchers.IO) {
        val ext = if (formatExt.lowercase() == "doc") "doc" else "docx"
        val cleanBase = sanitizeFileName(rawTitle.ifBlank { "Tài liệu mới" })
        val uniqueFile = uniqueInternalFile(cleanBase, ext)
        val initialBlocks = listOf(
            DocBlock.Paragraph(
                id = 1L,
                runs = listOf(com.example.model.DocRun(cleanBase, bold = true)),
                headingLevel = 1
            ),
            DocBlock.Paragraph(
                id = 2L,
                runs = listOf(com.example.model.DocRun(""))
            )
        )
        FileOutputStream(uniqueFile).use { out ->
            if (ext == "docx") {
                DocxEngine.write(initialBlocks, cleanBase, out)
            } else {
                DocEngine.writeDocRtf(initialBlocks, out)
            }
        }
        val now = System.currentTimeMillis()
        val entity = DocEntity(
            name = uniqueFile.name,
            extension = ext,
            categoryName = FileCategory.DOC.name,
            mimeType = mimeForExtension(ext),
            uriString = uniqueFile.absolutePath,
            isInternal = true,
            sizeBytes = uniqueFile.length(),
            lastModified = now,
            lastOpened = now
        )
        val id = docDao.upsert(entity)
        entity.copy(id = id)
    }

    suspend fun importUri(uri: Uri): DocEntity? = withContext(Dispatchers.IO) {
        runCatching {
            // Try persisting read/write permission for SAF URIs
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.onFailure {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }

            val meta = queryUriMetadata(uri)
            val displayName = meta.first.ifBlank { "Tài liệu" }
            val ext = displayName.substringAfterLast('.', "").lowercase()
                .ifBlank { extensionFromMime(meta.third) }
            val category = FileCategory.fromExtension(ext)
                ?: FileCategory.fromMimeType(meta.third)
                ?: FileCategory.DOC
            val now = System.currentTimeMillis()

            // For non-persistable intents (like ACTION_VIEW from other apps), copy to internal storage
            val existing = docDao.getByUri(uri.toString())
            if (existing != null) {
                docDao.updateLastOpened(existing.id, now)
                return@runCatching existing.copy(lastOpened = now)
            }

            val targetUriString: String
            val isInternal: Boolean
            val finalSize: Long
            val finalName: String

            // Safely copy to internal storage if small or non-persistable, or keep SAF URI if persistable
            val hasPersisted = context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
            if (hasPersisted) {
                targetUriString = uri.toString()
                isInternal = false
                finalSize = meta.second
                finalName = if (displayName.contains('.')) displayName else "$displayName.$ext"
            } else {
                val base = sanitizeFileName(displayName.substringBeforeLast('.').ifBlank { displayName })
                val dest = uniqueInternalFile(base, ext.ifBlank { "bin" })
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                } ?: return@runCatching null
                targetUriString = dest.absolutePath
                isInternal = true
                finalSize = dest.length()
                finalName = dest.name
            }

            val entity = DocEntity(
                name = finalName,
                extension = ext.ifBlank { "doc" },
                categoryName = category.name,
                mimeType = meta.third ?: mimeForExtension(ext),
                uriString = targetUriString,
                isInternal = isInternal,
                sizeBytes = finalSize,
                lastModified = now,
                lastOpened = now
            )
            val id = docDao.upsert(entity)
            entity.copy(id = id)
        }.getOrNull()
    }

    suspend fun readBytes(doc: DocEntity): ByteArray = withContext(Dispatchers.IO) {
        if (doc.isInternal) {
            File(doc.uriString).readBytes()
        } else {
            context.contentResolver.openInputStream(Uri.parse(doc.uriString))?.use { it.readBytes() }
                ?: error("Không thể đọc nội dung tệp từ URI.")
        }
    }

    /**
     * Copies a document to a seekable local File (required by PdfRenderer and reliable for media playback).
     */
    suspend fun getSeekableFile(doc: DocEntity): File = withContext(Dispatchers.IO) {
        if (doc.isInternal) {
            return@withContext File(doc.uriString)
        }
        val safeName = "viewer_${doc.id}_${sanitizeFileName(doc.name.substringBeforeLast('.'))}.${doc.extension}"
        val tempFile = File(shareCacheDir, safeName)
        context.contentResolver.openInputStream(Uri.parse(doc.uriString))?.use { input ->
            FileOutputStream(tempFile).use { output -> input.copyTo(output) }
        } ?: error("Không thể sao chép tạm tệp để hiển thị.")
        tempFile
    }

    /**
     * Saves edited document blocks back to the document (supports both .DOCX OOXML and .DOC Unicode RTF).
     * Returns true if saved directly in place; throws on unwriteable SAF URI.
     */
    suspend fun saveWordDocument(doc: DocEntity, blocks: List<DocBlock>, targetFormat: String = doc.extension): DocEntity =
        withContext(Dispatchers.IO) {
            val isDocx = targetFormat.lowercase() == "docx"
            val title = doc.name.substringBeforeLast('.')
            val bytes = if (isDocx) {
                DocxEngine.writeToBytes(blocks, title)
            } else {
                java.io.ByteArrayOutputStream().also { DocEngine.writeDocRtf(blocks, it) }.toByteArray()
            }
            val now = System.currentTimeMillis()
            if (doc.isInternal && targetFormat.equals(doc.extension, ignoreCase = true)) {
                val f = File(doc.uriString)
                f.writeBytes(bytes)
                docDao.updateFileStats(doc.id, f.length(), now)
                return@withContext doc.copy(sizeBytes = f.length(), lastModified = now)
            } else if (!doc.isInternal && targetFormat.equals(doc.extension, ignoreCase = true)) {
                // Attempt direct overwrite on SAF URI if writable
                val wrote = runCatching {
                    context.contentResolver.openOutputStream(Uri.parse(doc.uriString), "wt")?.use {
                        it.write(bytes)
                    } != null
                }.getOrDefault(false)
                if (wrote) {
                    docDao.updateFileStats(doc.id, bytes.size.toLong(), now)
                    return@withContext doc.copy(sizeBytes = bytes.size.toLong(), lastModified = now)
                }
            }
            // Otherwise create a new internal copy with requested format (e.g., converting .DOC -> .DOCX)
            val newExt = if (isDocx) "docx" else "doc"
            val newFile = uniqueInternalFile(sanitizeFileName(title), newExt)
            newFile.writeBytes(bytes)
            val newEntity = DocEntity(
                name = newFile.name,
                extension = newExt,
                categoryName = FileCategory.DOC.name,
                mimeType = mimeForExtension(newExt),
                uriString = newFile.absolutePath,
                isInternal = true,
                sizeBytes = newFile.length(),
                lastModified = now,
                lastOpened = now
            )
            val id = docDao.upsert(newEntity)
            newEntity.copy(id = id)
        }

    suspend fun exportBlocksToUri(uri: Uri, blocks: List<DocBlock>, title: String, asDocx: Boolean) =
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                if (asDocx) DocxEngine.write(blocks, title, out)
                else DocEngine.writeDocRtf(blocks, out)
            } ?: error("Không thể ghi ra tệp đích.")
        }

    suspend fun renameDocument(doc: DocEntity, rawNewBaseName: String) = withContext(Dispatchers.IO) {
        val clean = sanitizeFileName(rawNewBaseName.ifBlank { return@withContext })
        val newFullName = "$clean.${doc.extension}"
        val now = System.currentTimeMillis()
        if (doc.isInternal) {
            val oldFile = File(doc.uriString)
            val newFile = uniqueInternalFile(clean, doc.extension)
            if (oldFile.exists() && oldFile.renameTo(newFile)) {
                docDao.rename(doc.id, newFile.name, newFile.absolutePath, now)
            }
        } else {
            docDao.rename(doc.id, newFullName, doc.uriString, now)
        }
    }

    suspend fun deleteDocument(doc: DocEntity) = withContext(Dispatchers.IO) {
        if (doc.isInternal) {
            runCatching { File(doc.uriString).delete() }
        }
        docDao.deleteById(doc.id)
    }

    suspend fun toggleFavorite(doc: DocEntity) {
        docDao.updateFavorite(doc.id, !doc.isFavorite)
    }

    suspend fun touchLastOpened(doc: DocEntity) {
        docDao.updateLastOpened(doc.id, System.currentTimeMillis())
    }

    suspend fun createShareIntent(doc: DocEntity): Intent = withContext(Dispatchers.IO) {
        val shareUri: Uri = if (doc.isInternal) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(doc.uriString))
        } else {
            val file = getSeekableFile(doc)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        Intent(Intent.ACTION_SEND).apply {
            type = doc.mimeType.ifBlank { mimeForExtension(doc.extension) }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun queryUriMetadata(uri: Uri): Triple<String, Long, String?> {
        var name = ""
        var size = 0L
        val mime = context.contentResolver.getType(uri)
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0 && !c.isNull(nIdx)) name = c.getString(nIdx)
                    if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
                }
            }
        }
        if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/') ?: "Tài liệu"
        return Triple(name, size, mime)
    }

    private fun uniqueInternalFile(baseName: String, ext: String): File {
        val cleanExt = ext.trimStart('.').lowercase()
        var candidate = File(internalDocsDir, "$baseName.$cleanExt")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(internalDocsDir, "$baseName ($counter).$cleanExt")
            counter++
        }
        return candidate
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(80).ifBlank { "Tai_lieu" }
    }

    fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "rtf" -> "application/rtf"
        "txt" -> "text/plain"
        "pdf" -> "application/pdf"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "csv" -> "text/csv"
        "tsv" -> "text/tab-separated-values"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "mov" -> "video/quicktime"
        else -> "application/octet-stream"
    }

    private fun extensionFromMime(mime: String?): String = when (mime?.lowercase()) {
        "application/msword" -> "doc"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/pdf" -> "pdf"
        "application/vnd.ms-excel" -> "xls"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        "application/vnd.ms-powerpoint" -> "ppt"
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
        "text/csv" -> "csv"
        "text/plain" -> "txt"
        "application/rtf" -> "rtf"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "audio/mpeg" -> "mp3"
        "audio/wav" -> "wav"
        "audio/mp4" -> "m4a"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        else -> "bin"
    }
}
