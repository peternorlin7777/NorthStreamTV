package com.northstream.tv.core

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * A user-facing message that is localised only when it is rendered.
 *
 * Data layer failures carry one of these instead of a finished sentence, so the same error can be
 * shown in English on a device whose language is English and in Swedish on a Swedish device. An
 * argument may itself be a [UserMessage]; it is resolved first and inserted into the parent text,
 * which lets a message reuse a translated label ("live channels", "the TV guide") instead of
 * duplicating the surrounding sentence for every caller.
 */
data class UserMessage(
    @StringRes val resId: Int,
    val args: List<Any> = emptyList(),
) {
    constructor(@StringRes resId: Int, vararg args: Any) : this(resId, args.toList())

    /** Resolves the message with [context]'s current locale (used by tests and non-Compose code). */
    fun resolve(context: Context): String {
        val resolved = args.map { argument ->
            if (argument is UserMessage) argument.resolve(context) else argument
        }
        return if (resolved.isEmpty()) {
            context.getString(resId)
        } else {
            context.getString(resId, *resolved.toTypedArray())
        }
    }
}

/** Resolves a [UserMessage] in a composable, following the composition's locale. */
@Composable
fun UserMessage.text(): String {
    val resolved = ArrayList<Any>(args.size)
    for (argument in args) {
        resolved += if (argument is UserMessage) argument.text() else argument
    }
    return stringResource(resId, *resolved.toTypedArray())
}

/** A failure that already knows how it should be explained to a viewer. */
interface UserFacingError {
    val userMessage: UserMessage
}

/** The localisable explanation of a failure, when the throwable has one. */
fun Throwable.userMessageOrNull(): UserMessage? = (this as? UserFacingError)?.userMessage
