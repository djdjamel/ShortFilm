package com.shortfilm.core.common

import java.util.Locale

object DurationFormatters {
    fun formatSecondsCompact(seconds: Int): String {
        if (seconds < 60) return "${seconds}s"
        val min = seconds / 60
        val rem = seconds % 60
        return if (rem == 0) "${min}m" else "${min}m ${rem}s"
    }

    fun formatMillisAsSeconds(durationMs: Long): String {
        val sec = durationMs / 1000.0
        return if (durationMs % 1000L == 0L) {
            "${durationMs / 1000}s"
        } else {
            String.format(Locale.US, "%.1fs", sec)
        }
    }
}
