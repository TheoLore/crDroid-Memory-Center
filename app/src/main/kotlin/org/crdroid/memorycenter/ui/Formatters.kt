package org.crdroid.memorycenter.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun formatBytes(bytes: Long): String {
        val abs = bytes.coerceAtLeast(0L)
        return when {
            abs >= 1024L * 1024L * 1024L ->
                String.format(Locale.US, "%.2f GB", abs / (1024.0 * 1024.0 * 1024.0))
            abs >= 1024L * 1024L ->
                String.format(Locale.US, "%.0f MB", abs / (1024.0 * 1024.0))
            abs >= 1024L ->
                String.format(Locale.US, "%.0f KB", abs / 1024.0)
            else -> "$abs B"
        }
    }

    fun formatKb(kb: Long): String = formatBytes(kb * 1024L)

    fun formatRelativeTime(epochMs: Long, nowEpochMs: Long = System.currentTimeMillis()): String {
        if (epochMs <= 0L) return "Never opened"
        val diffMin = ((nowEpochMs - epochMs) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 2L -> "Just now"
            diffMin < 60L -> "${diffMin}m ago"
            diffMin < 1440L -> "${diffMin / 60L}h ago"
            else -> "${diffMin / 1440L}d ago"
        }
    }

    fun formatTimestamp(epochMs: Long): String =
        SimpleDateFormat("MMM d, HH:mm:ss", Locale.US).format(Date(epochMs))
}
