package com.northstream.tv.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.northstream.tv.R

/**
 * A provider runtime parsed into a shape the UI can localise.
 *
 * Xtream panels publish runtimes in at least three shapes: `HH:MM:SS` (`00:45:00`), plain
 * seconds (`5400`) and a free-text label (`45 min`, `1h 32min`). Free text is passed through
 * unchanged instead of being guessed at, so the app never shows an invented runtime.
 */
internal sealed interface RuntimeLabel {
    data class Hours(val hours: Int) : RuntimeLabel
    data class Minutes(val minutes: Int) : RuntimeLabel
    data class HoursMinutes(val hours: Int, val minutes: Int) : RuntimeLabel
    data class Raw(val text: String) : RuntimeLabel
}

internal fun parseRuntimeLabel(raw: String?): RuntimeLabel? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null

    if (value.contains(':')) {
        val parts = value.split(':')
        val numbers = parts.map { it.trim().toIntOrNull() }
        if (numbers.all { it != null }) {
            val totalMinutes = when (numbers.size) {
                3 -> numbers[0]!! * 60 + numbers[1]!!
                2 -> numbers[0]!!
                else -> return RuntimeLabel.Raw(value)
            }
            return runtimeLabel(totalMinutes)
        }
        return RuntimeLabel.Raw(value)
    }

    if (value.all { it.isDigit() }) {
        // Four or more digits is a second count (e.g. 5400); three or fewer is minutes.
        return runtimeLabel(if (value.length >= 4) value.toInt() / 60 else value.toInt())
    }

    return RuntimeLabel.Raw(value)
}

private fun runtimeLabel(totalMinutes: Int): RuntimeLabel? {
    if (totalMinutes <= 0) return null
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours <= 0 -> RuntimeLabel.Minutes(minutes)
        minutes == 0 -> RuntimeLabel.Hours(hours)
        else -> RuntimeLabel.HoursMinutes(hours, minutes)
    }
}

/** Localised runtime, or null when the provider sent nothing usable. */
@Composable
internal fun formatRuntimeLabel(raw: String?): String? =
    when (val label = parseRuntimeLabel(raw)) {
        null -> null
        is RuntimeLabel.Raw -> label.text
        is RuntimeLabel.Hours -> stringResource(R.string.runtime_hours, label.hours)
        is RuntimeLabel.Minutes -> stringResource(R.string.runtime_minutes, label.minutes)
        is RuntimeLabel.HoursMinutes ->
            stringResource(R.string.runtime_hours_minutes, label.hours, label.minutes)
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

/** Localised `S1 E4` / `S1 A4` style episode label. */
@Composable
internal fun episodeLabel(season: Int, number: Int): String =
    stringResource(R.string.episode_label, season, number)
