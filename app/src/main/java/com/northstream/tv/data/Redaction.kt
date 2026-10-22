package com.northstream.tv.data

/**
 * Removes credentials from URLs before they are shown or (in the future) logged.
 *
 * Xtream puts the username and password directly in the path
 * (`/live/user/pass/123.m3u8`) and sometimes in the query string, so a raw stream URL must
 * never reach a log line, a crash report or a screenshot.
 */
object Redaction {

    private val PATH_CREDENTIALS = Regex("(/(?:live|movie|series)/)[^/?#]+/[^/?#]+/")
    private val QUERY_PASSWORD = Regex("([?&](?:password|pass|username|user)=)[^&]*")

    fun url(value: String): String = value
        .replace(PATH_CREDENTIALS, "$1***/***/")
        .replace(QUERY_PASSWORD, "$1***")
}
