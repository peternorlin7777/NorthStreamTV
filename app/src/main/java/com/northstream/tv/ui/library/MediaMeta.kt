package com.northstream.tv.ui.library

/**
 * Turns a provider runtime value into something a viewer can read.
 *
 * Xtream panels publish runtimes in at least three shapes: `HH:MM:SS` (`00:45:00`), plain
 * seconds (`5400`) and a free-text label (`45 min`, `1h 32min`). Anything that cannot be parsed
 * is returned unchanged instead of being guessed at, so the app never shows an invented runtime.
 */
internal fun formatRuntimeLabel(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null

    if (value.contains(':')) {
        val parts = value.split(':')
        val numbers = parts.map { it.trim().toIntOrNull() }
        if (numbers.all { it != null }) {
            val totalMinutes = when (numbers.size) {
                3 -> numbers[0]!! * 60 + numbers[1]!!
                2 -> numbers[0]!!
                else -> return value
            }
            return minutesLabel(totalMinutes)
        }
        return value
    }

    if (value.all { it.isDigit() }) {
        // Four or more digits is a second count (e.g. 5400); three or fewer is minutes.
        return minutesLabel(if (value.length >= 4) value.toInt() / 60 else value.toInt())
    }

    return value
}

private fun minutesLabel(totalMinutes: Int): String? {
    if (totalMinutes <= 0) return null
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours <= 0 -> "$minutes min"
        minutes == 0 -> "$hours tim"
        else -> "$hours tim $minutes min"
    }
}

/** Normalises a rating for display (`7.500000` → `7.5`), or null when there is no rating. */
internal fun formatRating(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty() || value.equals("0", ignoreCase = true)) return null
    val number = value.toDoubleOrNull() ?: return value
    if (number <= 0.0) return null
    return if (number % 1.0 == 0.0) number.toInt().toString() else String.format("%.1f", number)
}

/**
 * The rating as a number, for sorting only. Handles `7.5`, `7,5` and `7.5/10`; a missing or
 * zero rating is null so those titles land at the end of a rating sort instead of first.
 */
internal fun ratingValue(raw: String?): Double? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    val number = value.substringBefore('/').replace(',', '.').trim().toDoubleOrNull()
    return number?.takeIf { it > 0.0 }
}

/** `S1 A4` style episode label. */
internal fun episodeLabel(season: Int, number: Int): String = "S$season A$number"
