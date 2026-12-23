package com.northstream.tv.data.xtream

import androidx.annotation.StringRes
import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import java.io.BufferedInputStream
import java.io.InputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeToSequence
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Defensive helpers for reading Xtream responses.
 *
 * Xtream servers disagree on types: `stream_id` can be `101` or `"101"`, `rating` can be
 * `7.5`, `"7.5"` or `null`, and `auth` can be `1`, `"1"` or `true`. Reading through
 * [JsonElement] avoids a serializer per field and never crashes on a single odd value.
 *
 * Two ways of reading a response exist:
 *
 * - [objectSequence] streams a top-level JSON array element by element from the HTTP response.
 *   Use it for endpoints with unbounded payloads (`get_vod_streams` can return tens of
 *   thousands of movies). Only one element's JSON tree is alive at a time, so memory stays
 *   proportional to the parsed result instead of the whole response.
 * - [array] / [objectOf] remain for the small, bounded answers (account info, categories,
 *   series detail, programme listings) where keeping the body string is harmless.
 *
 * An [OutOfMemoryError] is deliberately never caught here: pretending a memory failure is
 * "invalid JSON" hides the real problem and leaves the app running with an unstable heap.
 */
internal object XtreamJson {

    /** Buffer for the streaming reader; the response is never held in one string. */
    private const val STREAM_BUFFER_BYTES = 16 * 1024

    /** A non-array body this size is clearly not a small error object, so it is rejected. */
    private const val MAX_INLINE_BODY_BYTES = 64 * 1024

    private const val PEEK_LIMIT = 8 * 1024

    private const val TOKEN_ARRAY = '['.code
    private const val TOKEN_HTML = '<'.code

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    /**
     * Reads a complete array answer.
     *
     * A blank body is a failed request, not a provider without items: an interrupted or empty
     * HTTP 200 answer must never look like a legitimate empty catalog. A real `[]` is still a
     * legitimate empty answer and is returned as an empty array.
     */
    fun array(body: String, @StringRes whatRes: Int): JsonArray {
        if (body.isBlank()) throw emptyAnswer(whatRes)
        return when (val root = parse(body, whatRes)) {
            is JsonArray -> root
            is JsonObject -> {
                if (root.obj("user_info")?.int("auth") == 0) {
                    throw XtreamException(UserMessage(R.string.error_login_failed))
                }
                throw unexpected(whatRes)
            }
            else -> throw unexpected(whatRes)
        }
    }

    /**
     * Streams the objects of a top-level JSON array from [input].
     *
     * Each element is decoded on its own, so the caller receives one [JsonObject] at a time and
     * can map it straight into a domain model. Non-object elements are skipped, exactly like the
     * string based [array] path. The sequence reads from [input] lazily; the stream is owned by
     * the caller and must stay open while the sequence is consumed.
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun objectSequence(input: InputStream, @StringRes whatRes: Int): Sequence<JsonObject> = sequence {
        // Always wrap: the peek below marks and resets, which needs a buffer we control.
        val stream = BufferedInputStream(input, STREAM_BUFFER_BYTES)
        skipByteOrderMark(stream)

        when (peekFirstToken(stream)) {
            // A blank answer is a failed request, not a provider with zero items. A real `[]`
            // takes the array branch below and stays a legitimate empty catalog.
            null -> throw emptyAnswer(whatRes)
            TOKEN_HTML -> throw htmlResponse()
            TOKEN_ARRAY -> {
                try {
                    val elements = json.decodeToSequence<JsonElement>(
                        stream = stream,
                        deserializer = JsonElement.serializer(),
                        format = DecodeSequenceMode.ARRAY_WRAPPED,
                    )
                    for (element in elements) {
                        if (element is JsonObject) yield(element)
                    }
                } catch (error: SerializationException) {
                    throw parseFailure(whatRes, error)
                } catch (error: IllegalArgumentException) {
                    throw parseFailure(whatRes, error)
                }
            }
            // Xtream reports a rejected login and other problems as a single object.
            else -> rejectNonArray(stream, whatRes)
        }
    }

    fun objectOf(body: String, @StringRes whatRes: Int): JsonObject {
        if (body.isBlank()) {
            throw XtreamException(UserMessage(R.string.error_empty_response_for, listOf(UserMessage(whatRes))))
        }
        val root = parse(body, whatRes)
        return root as? JsonObject ?: throw unexpected(whatRes)
    }

    private fun parse(body: String, @StringRes whatRes: Int): JsonElement {
        val trimmed = body.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return JsonObject(emptyMap())
        if (trimmed.startsWith("<")) throw htmlResponse()
        return try {
            json.parseToJsonElement(trimmed)
        } catch (error: SerializationException) {
            throw parseFailure(whatRes, error)
        } catch (error: IllegalArgumentException) {
            throw parseFailure(whatRes, error)
        }
    }

    private fun parseFailure(@StringRes whatRes: Int, error: Throwable) = XtreamException(
        UserMessage(R.string.error_parse_payload, listOf(UserMessage(whatRes))),
        error,
        detail = "Xtream parse failure: ${error.message}",
    )

    private fun unexpected(@StringRes whatRes: Int) = XtreamException(
        UserMessage(R.string.error_unexpected_payload, listOf(UserMessage(whatRes))),
    )

    private fun htmlResponse() = XtreamException(UserMessage(R.string.error_html_response))

    /** The provider answered HTTP 200 but sent nothing: a failure, never an empty catalog. */
    private fun emptyAnswer(@StringRes whatRes: Int) = XtreamException(
        UserMessage(R.string.error_empty_response_for, listOf(UserMessage(whatRes))),
    )

    /**
     * Reads the beginning of a non-array answer and hands it to [array] so the caller gets the
     * same precise error it would get for a complete body (login rejected, unexpected object,
     * invalid JSON).
     */
    private fun rejectNonArray(stream: BufferedInputStream, @StringRes whatRes: Int): Nothing {
        val body = readLimited(stream, MAX_INLINE_BODY_BYTES)
        array(body, whatRes) // Always throws for a body that does not start with '['.
        throw unexpected(whatRes)
    }

    private fun readLimited(stream: InputStream, maxBytes: Int): String {
        val buffer = ByteArray(maxBytes)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buffer, total, maxBytes - total)
            if (read < 0) break
            total += read
        }
        return String(buffer, 0, total, Charsets.UTF_8)
    }

    /** Consumes a UTF-8 byte order mark, which some panels prepend to every answer. */
    private fun skipByteOrderMark(stream: BufferedInputStream) {
        stream.mark(3)
        val first = stream.read()
        val second = stream.read()
        val third = stream.read()
        val isBom = first == 0xEF && second == 0xBB && third == 0xBF
        if (!isBom) stream.reset()
    }

    /**
     * Returns the first non-whitespace byte without consuming it, or null when the answer is
     * empty. The peek is bounded so the buffer limit is never hit.
     */
    private fun peekFirstToken(stream: BufferedInputStream): Int? {
        stream.mark(PEEK_LIMIT)
        try {
            var byte = stream.read()
            var scanned = 0
            while (byte != -1 && byte.toChar().isWhitespace() && scanned < PEEK_LIMIT / 2) {
                byte = stream.read()
                scanned++
            }
            return if (byte == -1) null else byte
        } finally {
            stream.reset()
        }
    }

    fun JsonObject.text(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content.trim().takeIf { it.isNotEmpty() }
    }

    fun JsonObject.int(key: String): Int? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content.trim().toIntOrNull() ?: primitive.intOrNull
    }

    fun JsonObject.long(key: String): Long? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return primitive.content.trim().toLongOrNull() ?: primitive.longOrNull
    }

    fun JsonObject.bool(key: String): Boolean? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return when (primitive.content.trim().lowercase()) {
            "1", "true", "yes", "on" -> true
            "0", "false", "no", "off" -> false
            else -> null
        }
    }

    fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

    fun JsonObject.strings(key: String): List<String> =
        array(key).orEmpty().mapNotNull { element ->
            (element as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
        }
}
