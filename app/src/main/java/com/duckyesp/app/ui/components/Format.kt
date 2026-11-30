package com.duckyesp.app.ui.components

import java.text.DateFormat
import java.util.Date

object Format {
    fun elapsed(ms: Long): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val tenths = (ms % 1000) / 100
        return if (minutes > 0) "%d:%02d".format(minutes, seconds) else "%d.%d s".format(seconds, tenths)
    }

    fun relative(timestamp: Long, now: Long = System.currentTimeMillis()): String {
        val diff = (now - timestamp).coerceAtLeast(0)
        val minute = 60_000L
        val hour = 60 * minute
        val day = 24 * hour
        return when {
            diff < minute -> "just now"
            diff < hour -> "${diff / minute} min ago"
            diff < day -> "${diff / hour} h ago"
            diff < 7 * day -> "${diff / day} d ago"
            else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp))
        }
    }

    fun dateTime(timestamp: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))

    fun bytes(count: Int): String = if (count < 1024) "$count B" else "%.1f KB".format(count / 1024.0)
}
