package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.FileCategory

@Entity(tableName = "documents")
data class DocEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val extension: String,
    val categoryName: String,
    val mimeType: String,
    val uriString: String, // content://... for SAF files, file:// or absolute path for internal files
    val isInternal: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val lastOpened: Long,
    val isFavorite: Boolean = false
) {
    val category: FileCategory
        get() = runCatching { FileCategory.valueOf(categoryName) }
            .getOrElse { FileCategory.fromExtension(extension) ?: FileCategory.DOC }

    val isEditableWord: Boolean
        get() = extension.lowercase() in setOf("doc", "docx", "rtf", "txt")
}
