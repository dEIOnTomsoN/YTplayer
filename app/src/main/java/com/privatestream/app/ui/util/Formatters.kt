package com.privatestream.app.ui.util

import com.privatestream.app.domain.model.VideoItem
import java.util.Locale

fun formatDuration(totalSeconds: Long): String {
    if (totalSeconds < 0) return "0:00"
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

fun formatMs(ms: Long): String = formatDuration(ms / 1000)

private fun compact(n: Long): String {
    val (value, suffix) = when {
        n >= 1_000_000_000L -> n / 1e9 to "B"
        n >= 1_000_000L -> n / 1e6 to "M"
        n >= 1_000L -> n / 1e3 to "K"
        else -> return n.toString()
    }
    val text = String.format(Locale.US, if (value >= 100) "%.0f" else "%.1f", value).removeSuffix(".0")
    return text + suffix
}

/** Null when YouTube didn't report a count (-1). */
fun formatViews(count: Long): String? = if (count < 0) null else "${compact(count)} views"

fun formatSubscribers(count: Long): String? = if (count < 0) null else "${compact(count)} subscribers"

fun VideoItem.metaLine(): String =
    listOfNotNull(channelName.takeIf { it.isNotBlank() }, formatViews(viewCount), uploadedText)
        .joinToString(" \u00B7 ")

private val AGE_REGEX = Regex("""(\d+)\s+(second|minute|hour|day|week|month|year)s?\s+ago""", RegexOption.IGNORE_CASE)

/**
 * Parses YouTube's English relative dates ("3 days ago") into minutes so subscription feeds can
 * be roughly sorted. Returns null for anything else (other languages, "Premiered...", etc.).
 */
fun relativeAgeMinutes(text: String?): Long? {
    if (text == null) return null
    val match = AGE_REGEX.find(text) ?: return null
    val n = match.groupValues[1].toLongOrNull() ?: return null
    return when (match.groupValues[2].lowercase()) {
        "second" -> 0L
        "minute" -> n
        "hour" -> n * 60
        "day" -> n * 1_440
        "week" -> n * 10_080
        "month" -> n * 43_200
        "year" -> n * 525_600
        else -> null
    }
}

fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
