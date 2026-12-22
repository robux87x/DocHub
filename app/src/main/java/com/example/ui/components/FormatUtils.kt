package com.example.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        return if (idx == 0) "${value.toInt()} B"
        else String.format(Locale.US, "%.1f %s", value, units[idx])
    }

    fun formatRelativeTime(timestamp: Long): String {
        if (timestamp <= 0L) return ""
        val now = System.currentTimeMillis()
        val diff = (now - timestamp).coerceAtLeast(0L)
        return when {
            diff < 60_000L -> "Vừa xong"
            diff < 3_600_000L -> "${diff / 60_000L} phút trước"
            diff < 86_400_000L -> "${diff / 3_600_000L} giờ trước"
            diff < 172_800_000L -> "Hôm qua"
            else -> SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(timestamp))
        }
    }

    fun formatDurationMs(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val hrs = totalSec / 3600
        val min = (totalSec % 3600) / 60
        val sec = totalSec % 60
        return if (hrs > 0) String.format(Locale.US, "%d:%02d:%02d", hrs, min, sec)
        else String.format(Locale.US, "%02d:%02d", min, sec)
    }
}
