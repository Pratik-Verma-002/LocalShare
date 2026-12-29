package app.cwp.localshare.core.common.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object Formatters {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "0 B"
        if (bytes < 1024) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceAtMost(4)
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val value = bytes / 1024.0.pow(exp.toDouble())
        return String.format(Locale.US, if (value >= 100) "%.0f %s" else "%.1f %s", value, units[exp])
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "--"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> String.format(Locale.US, "%dh %dm", hrs, mins)
            mins > 0 -> String.format(Locale.US, "%dm %ds", mins, secs)
            else -> String.format(Locale.US, "%ds", secs)
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "< 1s"
        return formatEta((durationMs / 1000L).coerceAtLeast(1L))
    }

    fun formatDateTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun formatTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }
}
