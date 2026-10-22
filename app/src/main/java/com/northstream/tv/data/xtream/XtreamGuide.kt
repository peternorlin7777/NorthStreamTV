package com.northstream.tv.data.xtream

import com.northstream.tv.data.epg.GuideChannel
import com.northstream.tv.data.epg.GuideRepository
import com.northstream.tv.data.epg.GuideResult
import com.northstream.tv.data.epg.XmltvParser
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.Channel
import com.northstream.tv.data.model.PlaylistSource
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException

/**
 * Bulk TV guide for one Xtream profile.
 *
 * One request to `xmltv.php` covers every channel of the account, so the guide never fires a
 * request per visible channel. The parsed result is cached in memory for [CACHE_TTL_MS]; the
 * cache holds at most two profiles (a phone/TV app has one active profile at a time).
 *
 * A provider without XMLTV data returns [GuideResult.Empty] with an explanation — the UI then
 * falls back to the per-channel listing (`get_short_epg` / `get_simple_data_table`).
 */
class XtreamGuide(
    private val http: HttpFetcher,
    private val clock: () -> Long = System::currentTimeMillis,
) : GuideRepository {

    private data class CacheEntry(
        val result: GuideResult.Ready,
        val fetchedAtMillis: Long,
    )

    private val cache = object : LinkedHashMap<String, CacheEntry>(2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>): Boolean =
            size > MAX_CACHED_PROFILES
    }

    override suspend fun guide(
        source: PlaylistSource,
        channels: List<Channel>,
        windowStartMillis: Long,
        windowEndMillis: Long,
        force: Boolean,
    ): GuideResult {
        if (channels.isEmpty()) return GuideResult.Empty("Profilen har inga livekanaler att visa i guiden.")

        val channelIds = channels.mapNotNull { channel ->
            channel.epgChannelId?.trim()?.takeIf { it.isNotEmpty() }
        }.toSet()
        if (channelIds.isEmpty()) {
            return GuideResult.Empty(
                "Leverantören anger inget EPG-id (epg_channel_id) för kanalerna, så det finns ingen " +
                    "programtablå att visa. Välj en kanal för att försöka hämta program ändå.",
            )
        }

        val username = source.username?.trim().orEmpty()
        val password = source.password.orEmpty()
        if (username.isEmpty() || password.isEmpty()) {
            return GuideResult.Failed(
                "Användarnamn eller lösenord saknas i profilen. Redigera profilen och ange det igen.",
            )
        }

        val cached = cache[source.id]
        if (!force && cached != null && clock() - cached.fetchedAtMillis in 0..CACHE_TTL_MS) {
            return cached.result
        }

        val url = XtreamUrls.xmltvUrl(source.url, username, password)
        val parsed = try {
            http.useStream(url) { input ->
                XmltvParser.parse(
                    input = input,
                    windowStartMillis = windowStartMillis,
                    windowEndMillis = windowEndMillis,
                    channelIds = channelIds,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (timeout: SocketTimeoutException) {
            return GuideResult.Failed("TV-guiden svarade inte i tid. Kontrollera nätverket och försök igen.")
        } catch (unknownHost: UnknownHostException) {
            return GuideResult.Failed("Kunde inte hitta servern för TV-guiden. Kontrollera serveradressen.")
        } catch (error: java.io.IOException) {
            return GuideResult.Failed(
                "Kunde inte hämta TV-guiden från leverantören (${error.message ?: "nätverksfel"}).",
            )
        }

        val rows = channels.mapNotNull { channel ->
            val epgId = channel.epgChannelId?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val programmes = parsed.programmesByChannel[epgId] ?: return@mapNotNull null
            if (programmes.isEmpty()) return@mapNotNull null
            GuideChannel(channel = channel, programmes = programmes)
        }

        if (rows.isEmpty()) {
            return GuideResult.Empty(
                "Leverantören returnerade ingen programinformation för dina kanaler. " +
                    "Panelen saknar troligen XMLTV-stöd (xmltv.php).",
            )
        }

        val ready = GuideResult.Ready(
            channels = rows,
            windowStartMillis = windowStartMillis,
            windowEndMillis = windowEndMillis,
            truncated = parsed.truncated,
            channelsWithoutEpg = (channels.size - rows.size).coerceAtLeast(0),
        )
        cache[source.id] = CacheEntry(ready, clock())
        return ready
    }

    private companion object {
        const val CACHE_TTL_MS = 10 * 60 * 1000L
        const val MAX_CACHED_PROFILES = 2
    }
}
