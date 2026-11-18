package com.northstream.tv.data.xtream

import com.northstream.tv.R
import com.northstream.tv.core.UserMessage
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType

/** Raw values typed into the Xtream login form. */
data class XtreamLoginDraft(
    val name: String = "",
    val server: String = "",
    val username: String = "",
    val password: String = "",
)

enum class XtreamLoginField { SERVER, USERNAME, PASSWORD }

data class XtreamLoginValidation(
    val errors: Map<XtreamLoginField, UserMessage>,
    val normalizedServer: String?,
) {
    val isValid: Boolean get() = normalizedServer != null && errors.isEmpty()
}

/**
 * Pure validation for the login form so the rules can be unit tested without Compose.
 *
 * The profile name is optional; server, username and password are required. Server addresses
 * without a scheme are accepted and normalised to `http://`, and a pasted
 * `…/player_api.php` URL is reduced to its base address.
 */
object XtreamLoginValidator {

    fun validate(draft: XtreamLoginDraft): XtreamLoginValidation {
        val errors = linkedMapOf<XtreamLoginField, UserMessage>()
        val server = XtreamUrls.normalizeServer(draft.server)

        if (draft.server.isBlank()) {
            errors[XtreamLoginField.SERVER] = UserMessage(R.string.validation_server_required)
        } else if (server == null) {
            errors[XtreamLoginField.SERVER] = UserMessage(R.string.validation_server_invalid)
        }
        if (draft.username.isBlank()) {
            errors[XtreamLoginField.USERNAME] = UserMessage(R.string.validation_username_required)
        }
        if (draft.password.isEmpty()) {
            errors[XtreamLoginField.PASSWORD] = UserMessage(R.string.validation_password_required)
        }

        return XtreamLoginValidation(errors = errors, normalizedServer = server)
    }

    fun toSource(
        draft: XtreamLoginDraft,
        id: String,
        outputFormats: List<String> = emptyList(),
    ): PlaylistSource? {
        val validation = validate(draft)
        val server = validation.normalizedServer ?: return null
        if (!validation.isValid) return null

        return PlaylistSource(
            id = id,
            name = draft.name.trim().ifBlank { defaultName(server, draft.username) },
            type = SourceType.XTREAM,
            url = server,
            username = draft.username.trim(),
            password = draft.password,
            outputFormats = outputFormats.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct(),
        )
    }

    fun defaultName(server: String, username: String): String {
        val user = username.trim()
        return if (user.isEmpty()) "Xtream" else "Xtream · $user"
    }
}
