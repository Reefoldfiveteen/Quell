package com.reefx.quell.ui

import com.reefx.quell.data.local.SizeUnit
import com.reefx.quell.data.local.TempUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    fun formatBytes(bytes: Long, unit: SizeUnit): String {
        if (bytes <= 0L) return "0 B"
        val base = if (unit == SizeUnit.BINARY_MIB) 1024.0 else 1000.0
        val suffixes = if (unit == SizeUnit.BINARY_MIB) {
            arrayOf("B", "KiB", "MiB", "GiB", "TiB")
        } else {
            arrayOf("B", "KB", "MB", "GB", "TB")
        }
        var value = bytes.toDouble()
        var idx = 0
        while (value >= base && idx < suffixes.lastIndex) {
            value /= base
            idx++
        }
        return if (idx == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, suffixes[idx])
    }

    fun formatSpeed(bytesPerSec: Long, unit: SizeUnit): String {
        return "${formatBytes(bytesPerSec, unit)}/s"
    }

    fun formatTemp(tempC: Float, unit: TempUnit): String {
        return if (unit == TempUnit.FAHRENHEIT) {
            val f = (tempC * 9f / 5f) + 32f
            String.format(Locale.US, "%.1f°F", f)
        } else {
            String.format(Locale.US, "%.1f°C", tempC)
        }
    }

    fun formatUptime(uptimeMs: Long): String {
        val totalSeconds = (uptimeMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02dh %02dm %02ds", hours, minutes, seconds)
    }

    fun formatDateTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return "-"
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
        return sdf.format(Date(timestampMs))
    }
}
