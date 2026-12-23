package com.northstream.tv.data.local

import android.content.Context

/** Sources the viewer has switched off in the sources menu. Stored locally per device. */
class MytvSourceStateStore(context: Context) {
    private val preferences =
        context.applicationContext.getSharedPreferences("northstream_mytv_sources", Context.MODE_PRIVATE)

    fun disabledIds(): Set<String> = preferences.getStringSet(KEY_DISABLED, emptySet())?.toSet().orEmpty()

    fun setDisabled(sourceId: String, disabled: Boolean): Set<String> {
        val updated = disabledIds().toMutableSet()
        if (disabled) updated.add(sourceId) else updated.remove(sourceId)
        preferences.edit().putStringSet(KEY_DISABLED, updated).apply()
        return updated
    }

    fun remove(sourceId: String): Set<String> {
        val updated = disabledIds() - sourceId
        preferences.edit().putStringSet(KEY_DISABLED, updated).apply()
        return updated
    }

    private companion object {
        const val KEY_DISABLED = "disabled_sources"
    }
}
