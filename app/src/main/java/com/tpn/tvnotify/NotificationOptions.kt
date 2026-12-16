package com.tpn.tvnotify

import android.view.Gravity

/**
 * Maps the numeric option values that the Home Assistant client sends (notifications_android_tv
 * FONTSIZES, POSITIONS and TRANSPARENCIES) to what the overlay draws. Moved out of
 * ReceiverService without changing any value, so it can be unit tested.
 */
internal object NotificationOptions {
    private val lineBreakTag = Regex("<br */?>", RegexOption.IGNORE_CASE)

    fun fontSize(raw: String?): Float = when (raw?.toIntOrNull()) {
        1 -> 16f
        2 -> 24f
        3 -> 30f
        else -> 20f
    }

    fun position(raw: String?): Int = when (raw?.toIntOrNull() ?: 0) {
        1 -> Gravity.BOTTOM or Gravity.LEFT
        2 -> Gravity.TOP or Gravity.RIGHT
        3 -> Gravity.TOP or Gravity.LEFT
        4 -> Gravity.CENTER
        else -> Gravity.BOTTOM or Gravity.RIGHT
    }

    /** Alpha 0..255 for the background: transparency 1 is opaque and 5 is fully transparent. */
    fun alpha(raw: String?): Int {
        val transparency = (raw?.toIntOrNull() ?: 1).coerceIn(1, 5)
        return 255 * (5 - transparency) / 4
    }

    fun durationSeconds(raw: String?): Long = (raw?.toLongOrNull() ?: 5L).coerceIn(1L, 86400L)

    /** Home Assistant replaces newlines in the message with a br tag before it sends them. */
    fun lineBreaks(raw: String): String = lineBreakTag.replace(raw, "\n")
}
