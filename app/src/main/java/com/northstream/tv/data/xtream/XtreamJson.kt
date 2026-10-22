package com.northstream.tv.data.xtream

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Defensive helpers for reading Xtream responses.
 *
 * Xtream servers disagree on types: `stream_id` can be `101` or `"101"`, `rating` can be
 * `7.5`, `"7.5"` or `null`, and `auth` can be `1`, `"1"` or `true`. Reading through
 * [JsonElement] avoids a serializer per field and never crashes on a single odd value.
 */
internal object XtreamJson {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun array(body: String, what: String): JsonArray {
        if (body.isBlank()) return JsonArray(emptyList())
        return when (val root = parse(body, what)) {
            is JsonArray -> root
            is JsonObject -> {
                if (root.obj("user_info")?.int("auth") == 0) {
                    throw XtreamException("Inloggningen misslyckades. Kontrollera användarnamn och lösenord.")
                }
                throw XtreamException("Xtream-servern returnerade ett oväntat svar för $what.")
            }
            else -> throw XtreamException("Xtream-servern returnerade ett oväntat svar för $what.")
        }
    }

    fun objectOf(body: String, what: String): JsonObject {
        if (body.isBlank()) {
            throw XtreamException("Servern returnerade ett tomt svar för $what.")
        }
        val root = parse(body, what)
        return root as? JsonObject
            ?: throw XtreamException("Xtream-servern returnerade ett oväntat svar för $what.")
    }

    private fun parse(body: String, what: String): JsonElement {
        val trimmed = body.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return JsonObject(emptyMap())
        if (trimmed.startsWith("<")) {
            throw XtreamException(
                "Servern svarade med en webbsida i stället för Xtream-data. " +
                    "Kontrollera att serveradressen pekar på en Xtream-server (player_api.php).",
            )
        }
        return runCatching { json.parseToJsonElement(trimmed) }.getOrElse { error ->
            throw XtreamException(
                "Kunde inte tolka svaret från Xtream-servern för $what. " +
                    (error.message ?: "Ogiltig JSON."),
            )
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
