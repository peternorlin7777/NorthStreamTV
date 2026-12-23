package com.northstream.tv.data.local

import android.content.Context

/**
 * "Senaste sökningar" kept per profile on the device. Only the typed words are stored - never a
 * stream URL or a credential.
 */
class MytvRecentSearchStore(context: Context) {
    private val preferences =
        context.applicationContext.getSharedPreferences("northstream_mytv_search", Context.MODE_PRIVATE)

    fun load(sourceId: String): List<String> =
        preferences.getString(key(sourceId), null)
            ?.split(SEPARATOR)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    fun add(sourceId: String, query: String): List<String> {
        val clean = query.trim()
        if (clean.isEmpty()) return load(sourceId)
        val next = (listOf(clean) + load(sourceId).filterNot { it.equals(clean, ignoreCase = true) })
            .take(MAX_RECENT)
        persist(sourceId, next)
        return next
    }

    fun remove(sourceId: String, query: String): List<String> {
        val next = load(sourceId).filterNot { it == query }
        persist(sourceId, next)
        return next
    }

    fun clear(sourceId: String): List<String> {
        preferences.edit().remove(key(sourceId)).apply()
        return emptyList()
    }

    private fun persist(sourceId: String, values: List<String>) {
        preferences.edit().putString(key(sourceId), values.joinToString(SEPARATOR.toString())).apply()
    }

    private fun key(sourceId: String): String = "recent_$sourceId"

    private companion object {
        const val SEPARATOR = '\u001F'
        const val MAX_RECENT = 10
    }
}
