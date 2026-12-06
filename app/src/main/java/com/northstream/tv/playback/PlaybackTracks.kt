package com.northstream.tv.playback

/**
 * Which kind of media track a [PlaybackTrack] describes.
 *
 * Only these two are user-selectable in a television player. Video tracks are left to the engine's
 * own selection (adaptive streams must be free to climb and drop quality), so they never appear in
 * the overlay.
 */
enum class TrackKind { AUDIO, TEXT }

/**
 * One selectable track of the stream that is playing right now.
 *
 * This is an engine-independent description: no Media3 type leaks into the UI. The id is stable for
 * the lifetime of the current stream and is what the overlay sends back when the viewer picks a
 * track. A new stream gets new ids, so a stale id from the previous channel can never select
 * anything ([com.northstream.tv.playback.internal.ExoPlaybackEngine] drops it).
 *
 * Everything except [id], [kind] and [isSelected] is optional, because providers differ wildly: a
 * public test stream may have no language and no label at all.
 */
data class PlaybackTrack(
    val id: String,
    val kind: TrackKind,
    /** ISO 639-2/639-1 language code straight from the container, or null when unset. */
    val language: String? = null,
    /** The container's own track label, for example "Commentary". */
    val label: String? = null,
    /** Sample MIME type, for example `audio/mp4a-latm`; the UI turns it into a short name. */
    val codec: String? = null,
    /** Channel count for audio tracks; 0 when the container does not say. */
    val channelCount: Int = 0,
    val isSelected: Boolean = false,
    /** A subtitle the container marks as "forced" (signs and foreign dialogue only). */
    val isForced: Boolean = false,
    /** True for a subtitle file the player side-loads next to the stream. */
    val isExternal: Boolean = false,
)

/**
 * How the video is fitted into the screen.
 *
 * Media3's own `AspectRatioFrameLayout` already implements all of this, so the enum carries no
 * geometry: the Media3 host maps each value onto the corresponding resize mode. A second engine can
 * map the same three values onto its own scaling without the overlay changing.
 */
enum class VideoScale {
    /** Whole picture, black bars where the aspect ratio differs. Media3's default. */
    FIT,

    /** Stretch to the screen edges, ignoring the aspect ratio. */
    FILL,

    /** Fill the screen and crop the overhanging edges. */
    ZOOM,
}
