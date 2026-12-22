package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FileCategory
import com.example.ui.theme.JetBrainsMono

fun FileCategory.icon(): ImageVector = when (this) {
    FileCategory.DOC -> Icons.Outlined.Description
    FileCategory.PDF -> Icons.Outlined.PictureAsPdf
    FileCategory.XLS -> Icons.Outlined.TableChart
    FileCategory.PPT -> Icons.Outlined.Slideshow
    FileCategory.IMG -> Icons.Outlined.Image
    FileCategory.AUD -> Icons.Outlined.AudioFile
    FileCategory.VID -> Icons.Outlined.VideoFile
}

@Composable
fun FileTypeBadge(
    category: FileCategory,
    extension: String,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier
) {
    val dark = isSystemInDarkTheme()
    val accent = category.accentColor(dark)
    val container = category.containerColor(dark)
    val badgeText = extension.uppercase().take(4).ifBlank { category.shortBadge }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = category.icon(),
                contentDescription = category.label,
                tint = accent,
                modifier = Modifier.size(size * 0.42f)
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = badgeText,
                color = accent,
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Medium,
                fontSize = (size.value * 0.17f).coerceIn(7.5f, 10f).sp,
                lineHeight = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun CreateWordDocDialog(
    initialFormat: String = "docx",
    onDismiss: () -> Unit,
    onCreate: (title: String, formatExt: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var format by remember(initialFormat) { mutableStateOf(initialFormat.lowercase()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        title = {
            Text(
                text = "Tạo văn bản mới",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Tên tài liệu") },
                    placeholder = { Text("Ví dụ: Báo cáo tuần") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_doc_name_input")
                )
                Text(
                    text = "Chọn định dạng lưu",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FormatSelectCard(
                        ext = ".DOCX",
                        desc = "Khuyên dùng • Chuẩn Word",
                        selected = format == "docx",
                        onClick = { format = "docx" },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("select_format_docx")
                    )
                    FormatSelectCard(
                        ext = ".DOC",
                        desc = "Tương thích cũ • RTF",
                        selected = format == "doc",
                        onClick = { format = "doc" },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("select_format_doc")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title.trim().ifBlank { "Tài liệu mới" }, format) },
                modifier = Modifier.testTag("confirm_create_doc_button")
            ) {
                Text("Tạo & soạn thảo")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}

@Composable
private fun FormatSelectCard(
    ext: String,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val bgColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    else MaterialTheme.colorScheme.surface

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = bgColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = ext,
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Đã chọn",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
    }
}

@Composable
fun RenameDocDialog(
    currentName: String,
    extension: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val base = remember(currentName) { currentName.substringBeforeLast('.') }
    var input by remember(base) { mutableStateOf(base) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Đổi tên tệp", style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Tên mới (.$extension)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(input.trim()) },
                enabled = input.isNotBlank(),
                modifier = Modifier.testTag("confirm_rename_button")
            ) {
                Text("Lưu tên")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    fileName: String,
    isInternal: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Xóa tài liệu?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                text = if (isInternal) {
                    "Tệp \"$fileName\" sẽ bị xóa vĩnh viễn khỏi ứng dụng."
                } else {
                    "\"$fileName\" sẽ bị gỡ khỏi danh sách DocHub (tệp gốc trên thiết bị vẫn được giữ nguyên)."
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text("Xóa")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
fun LoadingViewerState(label: String = "Đang mở tài liệu...") {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(strokeWidth = 3.dp)
            Spacer(Modifier.height(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ErrorViewerState(message: String, onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Không thể hiển thị tệp",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = onBack) {
                Text("Quay lại thư viện")
            }
        }
    }
}
