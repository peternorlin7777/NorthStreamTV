package com.northstream.tv.playback

/**
 * Engine-independent playback status.
 *
 * Media3's `Player.STATE_*` constants never leave the engine: a different engine maps its own
 * states onto these four values, and the UI keeps working unchanged.
 */
enum class PlaybackStatus { IDLE, BUFFERING, READY, ENDED }

/**
 * Why a playback attempt failed, expressed as a reason the UI can translate.
 *
 * The engine deliberately does not know about `R.string` resources: it reports the category, and
 * the player overlay turns it into localised text. [PlaybackFailureReason.OTHER] carries the
 * engine's own code name so a diagnostic can still be shown without exposing a raw exception.
 *
 * The last two are the app's own ceilings rather than a provider error: the stream never produced
 * a picture ([START_TIMEOUT]) or stopped producing them ([STALLED]).
 */
enum class PlaybackFailureReason {
    HTTP,
    NETWORK,
    TIMEOUT,
    NOT_FOUND,
    PARSE,
    DECODER,
    OTHER,

    /** Nothing was ever drawn: the start ceiling expired (live 25 s, on demand 30 s). */
    START_TIMEOUT,

    /** A stream that had a picture stopped making progress for the stall ceiling (45 s). */
    STALLED,
}

/** A failed stream: the candidate list was exhausted. */
data class PlaybackFailure(
    val reason: PlaybackFailureReason,
    /** Engine-specific code name, shown only for [PlaybackFailureReason.OTHER]. */
    val codeName: String,
    /** How many candidates were tried before giving up (1 = the provider's single URL failed). */
    val candidateCount: Int,
)

/**
 * A short, transient message for the overlay ("trying next format", "resuming from 12:34").
 *
 * [id] changes for every new notice, so the UI can restart its auto-dismiss timer without
 * comparing strings.
 */
data class PlaybackNotice(
    val id: Int,
    val kind: Kind,
    val positionMs: Long = 0L,
    /** 1-based attempt number, used by [Kind.RECONNECTING]. */
    val attempt: Int = 0,
    /** How many attempts the current stream allows, used by [Kind.RECONNECTING]. */
    val maxAttempts: Int = 0,
) {
    enum class Kind {
        RECONNECTING,
        TRYING_NEXT_FORMAT,
        RESUMED_FROM,

        /** The device has no internet at all; playback waits for it instead of retrying. */
        NETWORK_OFFLINE,

        /** A network exists but Android has not validated it yet; playback waits as well. */
        NETWORK_WAITING,
    }
}

/**
 * Everything the player overlay renders that changes asynchronously.
 *
 * Position and duration are deliberately *not* here: they change every second and are read
 * directly from the engine by the overlay's existing one-second poll, which keeps this state
 * (and therefore recomposition) low-frequency.
 */
data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val isPlaying: Boolean = false,
    /**
     * Whether playback should run when it can, as opposed to [isPlaying] which is only true while
     * frames are actually moving. Backgrounding the app must pause on this, not on [isPlaying]:
     * a stream that is still buffering has `playWhenReady = true` and would otherwise start
     * playing audio in the background.
     */
    val playWhenReady: Boolean = false,
    /**
     * True while the platform holds playback back because another app (typically a call) owns the
     * audio focus. The engine still *intends* to play, so leaving the app in this state is exactly
     * when it would start audio on its own - in the background - the moment the call ends.
     */
    val suppressedByAudioFocus: Boolean = false,
    /** Index of the candidate currently loaded; 0 is the provider's preferred format. */
    val candidateIndex: Int = 0,
    /** Selectable audio tracks of the stream that is loaded right now; empty before the first READY. */
    val audioTracks: List<PlaybackTrack> = emptyList(),
    /** Selectable subtitle tracks; empty for content that ships without subtitles. */
    val textTracks: List<PlaybackTrack> = emptyList(),
    val failure: PlaybackFailure? = null,
    val notice: PlaybackNotice? = null,
) {
    /**
     * Subtitles are on when the container has a selected text track. Turning them off deselects
     * every text track, which is what Media3 reports back, so this never disagrees with the player.
     */
    val subtitlesEnabled: Boolean get() = textTracks.any { it.isSelected }
}
