package com.nmp.droid.data

data class MediaEntry(
    val uri: String,
    val title: String,
    val durationMs: Long,
    val isVideo: Boolean
) {
    fun formattedDuration(): String {
        if (durationMs <= 0) return ""
        val totalSeconds = durationMs / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    companion object {
        fun titleFromUri(uri: String): String {
            val path = uri.substringAfterLast('/')
            return java.net.URLDecoder.decode(path, "UTF-8")
        }
    }
}
