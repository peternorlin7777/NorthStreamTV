package com.northstream.tv.data.xtream

import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistDefaults
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.StreamKind
import java.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Friendly error for anything Xtream-specific (bad credentials, unexpected payload). */
class XtreamException(message: String) : IOException(message)

/**
 * Xtream Codes returns ids as either strings or numbers depending on server version, so all
 * ids go through this serializer instead of failing to parse.
 */
object FlexibleStringSerializer : KSerializer<String> {
    override val descriptor =
        PrimitiveSerialDescriptor("com.northstream.tv.FlexibleString", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String =
        if (decoder is JsonDecoder) {
            when (val element = decoder.decodeJsonElement()) {
                is JsonPrimitive -> element.content
                else -> ""
            }
        } else {
            decoder.decodeString()
        }

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}

@Serializable
private data class XtreamCategoryDto(
    @SerialName("category_id")
    @Serializable(with = FlexibleStringSerializer::class)
    val categoryId: String = "",
    @SerialName("category_name")
    val categoryName: String = "",
)

@Serializable
private data class XtreamLiveStreamDto(
    @SerialName("stream_id")
    @Serializable(with = FlexibleStringSerializer::class)
    val streamId: String = "",
    @SerialName("name")
    val name: String = "",
    @SerialName("stream_icon")
    val streamIcon: String? = null,
    @SerialName("epg_channel_id")
    val epgChannelId: String? = null,
    @SerialName("category_id")
    @Serializable(with = FlexibleStringSerializer::class)
    val categoryId: String = "",
)

/** Pure JSON → domain mapping, unit tested against recorded Xtream responses. */
object XtreamParser {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun parseCategories(body: String, kind: StreamKind = StreamKind.LIVE): List<Category> {
        val payload = requireJsonArray(body)
        val categories = runCatching {
            json.decodeFromString<List<XtreamCategoryDto>>(payload)
        }.getOrElse { error ->
            throw XtreamException("Kunde inte läsa kategorier från Xtream-servern (${error.message}).")
        }
        return categories.mapIndexedNotNull { index, dto ->
            val name = dto.categoryName.trim().ifEmpty { return@mapIndexedNotNull null }
            Category(
                id = dto.categoryId.ifBlank { "category_$index" },
                name = name,
                kind = kind,
            )
        }
    }

    fun parseLiveStreams(
        body: String,
        source: PlaylistSource,
        categories: List<Category>,
    ): List<Channel> {
        val payload = requireJsonArray(body)
        val streams = runCatching {
            json.decodeFromString<List<XtreamLiveStreamDto>>(payload)
        }.getOrElse { error ->
            throw XtreamException("Kunde inte läsa kanaler från Xtream-servern (${error.message}).")
        }
        val categoryNames = categories.associate { it.id to it.name }

        return streams.mapIndexedNotNull { index, dto ->
            val streamId = dto.streamId.trim()
            if (streamId.isEmpty()) return@mapIndexedNotNull null

            Channel(
                id = "${source.id}_$streamId",
                name = dto.name.trim().ifEmpty { "Kanal ${index + 1}" },
                streamUrl = XtreamUrls.liveStreamUrl(
                    host = source.url,
                    username = source.username.orEmpty(),
                    password = source.password.orEmpty(),
                    streamId = streamId,
                ),
                groupTitle = categoryNames[dto.categoryId] ?: PlaylistDefaults.UNCATEGORIZED_GROUP,
                logoUrl = dto.streamIcon?.trim()?.takeIf { it.isNotEmpty() },
                epgChannelId = dto.epgChannelId?.trim()?.takeIf { it.isNotEmpty() },
                kind = StreamKind.LIVE,
                sourceId = source.id,
            )
        }
    }

    /**
     * Xtream answers with a JSON object when authentication fails, e.g.
     * `{"user_info":{"auth":0}}`. Turn that into a readable error instead of a parse crash.
     */
    private fun requireJsonArray(body: String): String {
        val trimmed = body.trim()
        if (trimmed.startsWith("[")) return trimmed
        if (trimmed.isEmpty()) return "[]"

        if (trimmed.startsWith("{")) {
            val auth = runCatching {
                json.parseToJsonElement(trimmed)
                    .jsonObject["user_info"]
                    ?.jsonObject
                    ?.get("auth")
                    ?.jsonPrimitive
                    ?.intOrNull
            }.getOrNull()

            throw XtreamException(
                when (auth) {
                    0 -> "Inloggningen misslyckades. Kontrollera användarnamn och lösenord."
                    else -> "Xtream-servern returnerade ett oväntat svar. Kontrollera serveradressen."
                },
            )
        }

        throw XtreamException("Xtream-servern returnerade ett oväntat svar.")
    }
}
