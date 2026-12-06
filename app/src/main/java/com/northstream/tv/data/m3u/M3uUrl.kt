package com.northstream.tv.data.m3u

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Why a typed playlist address cannot be used. */
enum class M3uUrlProblem {
    /** Nothing typed at all. */
    BLANK,

    /** No scheme, no host, or something that is not a URL (e.g. `hej`, `192.168.1.10/list.m3u`). */
    MALFORMED,

    /** A real URL, but not one the app can fetch (e.g. `ftp://…`, `file://…`). */
    UNSUPPORTED_SCHEME,
}

/**
 * The one rule for an M3U playlist address, shared by the import form and the network boundary.
 *
 * A playlist is fetched over plain HTTP(S), so the address has to be an absolute `http`/`https`
 * URL with a host. Everything else about it is left alone: providers hand out addresses with a
 * port, a path, query parameters and percent-encoded credentials
 * (`https://panel.example:8080/get.php?username=a&password=b&type=m3u_plus&output=ts`), and those
 * are exactly what must keep working. A scheme is required rather than guessed, so a typo like
 * `hej` is refused instead of being turned into `http://hej` and failing minutes later.
 *
 * Demo content is not affected: it uses [com.northstream.tv.data.model.PlaylistDefaults.ASSET_SCHEME]
 * and never goes through this rule.
 */
object M3uUrl {

    /** Trims the typed value; the trimmed address is what may be stored. */
    fun normalize(raw: String): String = raw.trim()

    /** `null` when [raw] can be fetched as a playlist. */
    fun problem(raw: String): M3uUrlProblem? {
        val candidate = normalize(raw)
        if (candidate.isEmpty()) return M3uUrlProblem.BLANK

        val schemeEnd = candidate.indexOf("://")
        if (schemeEnd <= 0) return M3uUrlProblem.MALFORMED
        val scheme = candidate.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return M3uUrlProblem.UNSUPPORTED_SCHEME

        // OkHttp's parser rejects everything else: missing host, spaces, bad ports, empty labels.
        val parsed = candidate.toHttpUrlOrNull() ?: return M3uUrlProblem.MALFORMED
        if (parsed.host.isEmpty()) return M3uUrlProblem.MALFORMED
        return null
    }

    fun isValid(raw: String): Boolean = problem(raw) == null
}
