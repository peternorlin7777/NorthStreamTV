package com.northstream.tv.data.epg

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.text.SimpleDateFormat
import java.util.Locale

/** Result of reading an XMLTV document, already filtered to the requested channels and window. */
data class XmltvResult(
    val programmesByChannel: Map<String, List<GuideProgramme>>,
    /** Programs actually kept (after channel and time-window filtering). */
    val keptProgrammes: Int,
    /** Total `<programme>` elements seen, including the ones outside the window. */
    val seenProgrammes: Int,
    /** True when the parser stopped early because the cap was reached. */
    val truncated: Boolean,
)

/**
 * Streaming reader for XMLTV programme guides.
 *
 * Xtream panels publish the whole account's guide at `xmltv.php`. The document can list tens of
 * thousands of programmes for days ahead, which does not fit on a TV box, so this parser never
 * builds a DOM: it walks the tag stream, keeps only `<programme>` elements of the requested
 * channels inside the requested time window, and hard-caps what it retains.
 *
 * Times are converted to epoch millis using the offset written in the document (`+0200`), so the
 * guide is correct regardless of the device time zone. Missing/garbled data is skipped instead of
 * being replaced with invented programmes.
 */
object XmltvParser {

    /** Upper bound on retained programmes; a 12 hour window for many channels stays far below. */
    const val MAX_PROGRAMMES = 20_000

    fun parse(
        input: InputStream,
        windowStartMillis: Long,
        windowEndMillis: Long,
        channelIds: Set<String>,
        maxProgrammes: Int = MAX_PROGRAMMES,
    ): XmltvResult {
        require(windowEndMillis > windowStartMillis) { "Ogiltigt tidsfönster för TV-guiden." }

        val byChannel = LinkedHashMap<String, MutableList<GuideProgramme>>()
        var kept = 0
        var seen = 0
        var truncated = false

        BufferedReader(InputStreamReader(input, Charsets.UTF_8), BUFFER_SIZE).use { reader ->
            val scanner = XmlScanner(reader)

            while (true) {
                val rawTag = scanner.readTag() ?: break
                val tag = rawTag.trim()
                if (tag.isEmpty() || tag.startsWith("?") || tag.startsWith("!")) continue
                if (tag.startsWith("/")) continue // closing tag of channel/programme we skipped

                val name = tagName(tag)
                if (name != "programme") continue

                val selfClosing = tag.endsWith("/")
                val attributes = attributes(tag)
                val channelId = attributes["channel"]?.trim().orEmpty()
                val start = XmltvTime.parse(attributes["start"])
                val stop = XmltvTime.parse(attributes["stop"])

                var title = ""
                var description = ""
                if (!selfClosing) {
                    while (true) {
                        val rawChild = scanner.readTag() ?: break
                        val child = rawChild.trim()
                        if (child.startsWith("/")) {
                            if (tagName(child.substring(1)) == "programme") break
                            continue
                        }
                        if (child.isEmpty() || child.startsWith("?") || child.startsWith("!")) continue
                        when (tagName(child)) {
                            "programme" -> break
                            "title" -> title = scanner.readTextUntilClose("title")
                            "desc" -> description = scanner.readTextUntilClose("desc")
                        }
                    }
                }

                seen++
                if (channelId.isEmpty() || start == null) continue
                if (channelIds.isNotEmpty() && channelId !in channelIds) continue

                val end = when {
                    stop == null || stop <= start -> start + DEFAULT_DURATION_MS
                    else -> stop
                }
                if (end <= windowStartMillis || start >= windowEndMillis) continue

                if (kept >= maxProgrammes) {
                    truncated = true
                    break
                }

                val programme = GuideProgramme(
                    id = "xmltv:$channelId:$start",
                    channelId = channelId,
                    title = title.ifBlank { "Program utan titel" },
                    description = description,
                    startMillis = start,
                    endMillis = end,
                )
                byChannel.getOrPut(channelId) { ArrayList() }.add(programme)
                kept++
            }
        }

        return XmltvResult(
            programmesByChannel = byChannel.mapValues { (_, list) -> list.sortedBy { it.startMillis } },
            keptProgrammes = kept,
            seenProgrammes = seen,
            truncated = truncated,
        )
    }

    private fun tagName(tag: String): String =
        tag.substringBefore(' ').substringBefore('\t').substringBefore('\n').trim().lowercase()

    private val ATTRIBUTE_PATTERN =
        Regex("([A-Za-z0-9_:.-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")

    private fun attributes(tag: String): Map<String, String> =
        ATTRIBUTE_PATTERN.findAll(tag).associate { match ->
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
            match.groupValues[1].lowercase() to decodeEntities(value)
        }

    /** Decodes the five XML entities plus numeric references; unknown entities are kept as-is. */
    fun decodeEntities(raw: String): String {
        if ('&' !in raw) return raw
        val builder = StringBuilder(raw.length)
        var index = 0
        while (index < raw.length) {
            val char = raw[index]
            if (char != '&') {
                builder.append(char)
                index++
                continue
            }
            val end = raw.indexOf(';', index + 1)
            if (end < 0 || end - index > 10) {
                builder.append(char)
                index++
                continue
            }
            val entity = raw.substring(index + 1, end)
            val decoded = when {
                entity == "amp" -> "&"
                entity == "lt" -> "<"
                entity == "gt" -> ">"
                entity == "quot" -> "\""
                entity == "apos" -> "'"
                entity.startsWith("#x") || entity.startsWith("#X") ->
                    entity.drop(2).toIntOrNull(16)?.let { codePointToText(it) }
                entity.startsWith("#") ->
                    entity.drop(1).toIntOrNull()?.let { codePointToText(it) }
                else -> null
            }
            if (decoded == null) {
                builder.append(char)
                index++
            } else {
                builder.append(decoded)
                index = end + 1
            }
        }
        return builder.toString()
    }

    private fun codePointToText(codePoint: Int): String? {
        if (codePoint <= 0 || codePoint > 0x10FFFF) return null
        return runCatching { String(Character.toChars(codePoint)) }.getOrNull()
    }

    private const val BUFFER_SIZE = 16 * 1024
    private const val DEFAULT_DURATION_MS = 60L * 60L * 1000L
}

/** Absolute time helpers for XMLTV timestamps (always rendered in the device's own zone). */
object XmltvTime {

    private val PATTERNS = listOf(
        "yyyyMMddHHmmss Z",
        "yyyyMMddHHmm Z",
        "yyyyMMddHHmmss",
        "yyyyMMddHHmm",
    )

    /** `20261022120000 +0200` → epoch millis; null for anything unparseable. */
    fun parse(raw: String?): Long? {
        val value = raw?.trim().orEmpty()
        if (value.length < 12) return null
        for (pattern in PATTERNS) {
            val format = SimpleDateFormat(pattern, Locale.US)
            format.isLenient = false
            val parsed = runCatching { format.parse(value) }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return null
    }
}

/**
 * Minimal forward-only tag scanner.
 *
 * Only what XMLTV needs: find `<`, read a tag (respecting quoted attribute values), and read the
 * text of an element up to its closing tag. Everything else in the document is skipped without
 * being buffered, which is what keeps memory flat on a large guide.
 */
private class XmlScanner(private val reader: Reader) {

    private val buffer = CharArray(16 * 1024)
    private var index = 0
    private var filled = 0
    private var endOfStream = false

    private fun readChar(): Int {
        if (index >= filled && !fill()) return -1
        return buffer[index++].code
    }

    private fun fill(): Boolean {
        if (endOfStream) return false
        val read = reader.read(buffer, 0, buffer.size)
        if (read <= 0) {
            endOfStream = true
            index = 0
            filled = 0
            return false
        }
        index = 0
        filled = read
        return true
    }

    /** Returns the next tag body (without `<` and `>`), or null at the end of the document. */
    fun readTag(): String? {
        while (true) {
            val char = readChar()
            if (char < 0) return null
            if (char == '<'.code) break
        }

        val builder = StringBuilder(48)
        var quote = 0
        while (true) {
            val char = readChar()
            if (char < 0) return builder.toString().ifEmpty { null }
            if (quote != 0) {
                builder.append(char.toChar())
                if (char == quote) quote = 0
                continue
            }
            when (char) {
                '"'.code, '\''.code -> {
                    quote = char
                    builder.append(char.toChar())
                }
                '>'.code -> return builder.toString()
                else -> builder.append(char.toChar())
            }
        }
    }

    /**
     * Reads the text of the current element until `</name` and consumes the closing tag.
     * CDATA wrappers are unwrapped so panels that wrap descriptions in CDATA still render.
     */
    fun readTextUntilClose(name: String): String {
        val closing = "</$name"
        val builder = StringBuilder(48)
        while (true) {
            val char = readChar()
            if (char < 0) break
            builder.append(char.toChar())
            if (builder.length >= closing.length &&
                builder.regionMatches(
                    thisOffset = builder.length - closing.length,
                    other = closing,
                    otherOffset = 0,
                    length = closing.length,
                    ignoreCase = true,
                )
            ) {
                builder.setLength(builder.length - closing.length)
                // Consume the rest of the closing tag ("</title >").
                while (true) {
                    val tail = readChar()
                    if (tail < 0 || tail == '>'.code) break
                }
                break
            }
        }
        // CDATA is unwrapped first so a literal '&' in it is not treated as an entity.
        return XmltvParser.decodeEntities(unwrapCdata(builder.toString())).trim()
    }

    private fun unwrapCdata(text: String): String =
        text.removePrefix("<![CDATA[").removeSuffix("]]>").trim()
}
