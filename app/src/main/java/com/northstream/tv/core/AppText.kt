package com.northstream.tv.core

import android.content.Context
import androidx.annotation.StringRes

/**
 * Resolves user-facing text for code that has no `@Composable` scope: repository errors,
 * view-model fallbacks and other messages that end up in a screen.
 *
 * The application context is set once when the container is created (and by the Application
 * before it), so every string follows the device language without passing a `Context` through
 * the data layer.
 */
object AppText {

    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun get(@StringRes id: Int, vararg args: Any): String {
        val context = checkNotNull(appContext) { "AppText has not been initialised" }
        return context.getString(id, *args)
    }
}
