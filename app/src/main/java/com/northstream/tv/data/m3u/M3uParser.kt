package com.northstream.tv.data.m3u

import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.Playlist
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.StreamKind

/**
 * Parser for extended M3U/M3U8 playlists:
 *
 * ```
 * #EXTM3U
 * #EXTINF:-1 tvg-id="svt1.se" tvg-logo="https://…/svt1.png" group-title="Sverige",SVT 1
 * #EXTVLCOPT:http-user-agent=…
 * https://example.com/stream.m3u8
 * ```
 *
 * Pure Kotlin and fully unit tested, so it runs without a device.
 */
object M3uParser {

    private val ATTRIBUTE_REGEX = Regex("([A-Za-z0-9_-]+)=\"([^\"]*)\"")

    fun parse(content: String, sourceId: String): Playlist {
        val channels = mutableListOf<Channel>()
        val usedIds = mutableSetOf<String>()
        var pendingName: String? = null
        var pendingAttributes: Map<String, String> = emptyMap()
        var pendingGroup: String? = null
        var index = 0

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attributesText = line.substringBeforeLastComma()
                    pendingAttributes = parseAttributes(attributesText)
                    pendingName = parseDisplayName(line) ?: pendingAttributes["tvg-name"]
                    pendingGroup = null
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingGroup = line.substringAfter(':').trim().ifEmpty { null }
                }

                line.startsWith("#") -> Unit // #EXTM3U, #EXTVLCOPT, #EXT-X-* etc.

                else -> {
                    // With no #EXTINF title, the position is the only neutral label available.
                    val name = pendingName?.takeIf { it.isNotBlank() } ?: "${index + 1}"
                    val group = pendingGroup
                        ?: pendingAttributes["group-title"]?.takeIf { it.isNotBlank() }
                        ?: PlaylistDefaults.UNCATEGORIZED_GROUP

                    channels += Channel(
                        // Derived from the stream URL, not the list position: a reordered playlist
                        // must not orphan favourites or change what the user starred.
                        id = stableId(sourceId, line, usedIds),
                        name = name,
                        streamUrl = line,
                        groupTitle = group,
                        logoUrl = pendingAttributes["tvg-logo"]?.takeIf { it.isNotBlank() },
                        epgChannelId = pendingAttributes["tvg-id"]?.takeIf { it.isNotBlank() },
                        kind = StreamKind.LIVE,
                        sourceId = sourceId,
                        // `tvg-chno` / `channel-number` are the playlist's own channel numbers.
                        number = (pendingAttributes["tvg-chno"] ?: pendingAttributes["channel-number"])
                            ?.trim()
                            ?.toIntOrNull()
                            ?.takeIf { it > 0 },
                    )
                    index++
                    pendingName = null
                    pendingAttributes = emptyMap()
                    pendingGroup = null
                }
            }
        }

        return Playlist(
            sourceId = sourceId,
            categories = buildCategories(channels),
            channels = channels,
        )
    }

    /** FNV-1a over the stream URL, so the id is stable across restarts and reorderings. */
    private fun stableId(sourceId: String, streamUrl: String, used: MutableSet<String>): String {
        var hash = 0x811C9DC5u
        for (byte in streamUrl.toByteArray(Charsets.UTF_8)) {
            hash = (hash xor byte.toUByte().toUInt()) * 0x01000193u
        }
        val base = "${sourceId}_${hash.toString(16).padStart(8, '0')}"
        var candidate = base
        var suffix = 2
        while (!used.add(candidate)) {
            candidate = "${base}_$suffix"
            suffix++
        }
        return candidate
    }

    private fun buildCategories(channels: List<Channel>): List<Category> =
        channels.map { it.groupTitle }
            .distinct()
            .mapIndexed { position, name ->
                Category(id = "group_$position", name = name, kind = StreamKind.LIVE)
            }

    private fun parseAttributes(header: String): Map<String, String> =
        ATTRIBUTE_REGEX.findAll(header)
            .associate { match -> match.groupValues[1].lowercase() to match.groupValues[2].trim() }

    /**
     * The display name is everything after the last comma that is not inside a quoted
     * attribute value, e.g. `#EXTINF:-1 tvg-name="A,B",Kanal 1` → `Kanal 1`.
     */
    private fun parseDisplayName(header: String): String? {
        var insideQuotes = false
        var lastComma = -1
        for (position in header.indices) {
            when (header[position]) {
                '"' -> insideQuotes = !insideQuotes
                ',' -> if (!insideQuotes) lastComma = position
            }
        }
        if (lastComma < 0 || lastComma == header.lastIndex) return null
        return header.substring(lastComma + 1).trim().ifEmpty { null }
    }

    private fun String.substringBeforeLastComma(): String {
        var insideQuotes = false
        var lastComma = -1
        for (position in indices) {
            when (this[position]) {
                '"' -> insideQuotes = !insideQuotes
                ',' -> if (!insideQuotes) lastComma = position
            }
        }
        return if (lastComma < 0) this else substring(0, lastComma)
    }
}
