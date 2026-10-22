package com.northstream.tv.data.xtream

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
    val errors: Map<XtreamLoginField, String>,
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
        val errors = linkedMapOf<XtreamLoginField, String>()
        val server = XtreamUrls.normalizeServer(draft.server)

        if (draft.server.isBlank()) {
            errors[XtreamLoginField.SERVER] =
                "Ange serveradress, t.ex. http://panel.example:8080."
        } else if (server == null) {
            errors[XtreamLoginField.SERVER] =
                "Ogiltig serveradress. Använd http:// eller https://, valfri port och ingen sökväg " +
                    "(t.ex. http://panel.example:8080)."
        }
        if (draft.username.isBlank()) {
            errors[XtreamLoginField.USERNAME] = "Ange användarnamn."
        }
        if (draft.password.isEmpty()) {
            errors[XtreamLoginField.PASSWORD] = "Ange lösenord."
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
        return if (user.isEmpty()) "Xtream-konto" else "Xtream · $user"
    }
}
