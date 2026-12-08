package com.northstream.tv.ui

import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackSelectionParameters
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Minimal media3 player that records the calls the player overlay makes.
 *
 * Shared by the player tests so they all exercise the same fake instead of keeping copies in sync.
 * It echoes the media items it is given, which is what lets the engine's stale-stream guard work in
 * tests exactly as it does against a real `ExoPlayer`.
 */
internal class RecordingPlayer(looper: Looper) : SimpleBasePlayer(looper) {

    var stopCalled = false
    var releaseCalled = false
    var releaseCalls = 0

    /** Called at the start of `handleStop`, so a test can check the closing order. */
    var onStop: (() -> Unit)? = null
    var prepared = false
    var lastMediaItems = 0

    /** Number of `setMediaItem` calls: one per loaded stream or candidate. */
    var setMediaItemCalls = 0

    /** The URLs loaded, in order. */
    val mediaUris = mutableListOf<String?>()

    /** Every position the engine asked to seek to, in order. */
    val seekPositions = mutableListOf<Long>()

    /** The start position handed to each `setMediaItem`, in order. */
    val mediaStartPositions = mutableListOf<Long>()

    /** Where the player claims to be, which is what a VOD reconnect must preserve. */
    private var reportedPositionMs = 0L

    /**
     * The duration the player reports. 0 leaves it unset, which is how a live stream with no known
     * length behaves - the seek rail must then not exist. A test that needs a VOD timeline sets it.
     */
    var durationMs: Long = 0L

    /**
     * The state the fake reports, when a test wants a real player's *state*, not a flag: the engine's
     * timeout reads `player.playbackState` and the overlay reads the listener, so both are driven
     * through this. Null means "derive it": READY once an item is loaded, ENDED after [finish].
     */
    private var playbackStateOverride: Int? = null

    /**
     * Loading, the way `ExoPlayer` reports after `prepare()`: no picture yet, and the engine's
     * start/stall ceilings are the only thing that will end the wait.
     */
    fun reportBuffering() {
        playbackStateOverride = Player.STATE_BUFFERING
        invalidateState()
    }

    /** A picture is on screen again; the watchdog must stand down. */
    fun reportReady() {
        playbackStateOverride = Player.STATE_READY
        invalidateState()
    }

    /** Whether the engine asked the platform to hand it audio focus. */
    var audioFocusHandled: Boolean? = null

    /** Every playWhenReady the player was asked for, in order. */
    val playWhenReadyCalls = mutableListOf<Boolean>()

    /** Every track selection the engine applied, in order; this is how a choice reaches Media3. */
    val trackSelectionParameters = mutableListOf<TrackSelectionParameters>()

    /** The side-loaded subtitle files per loaded media item, in order. */
    val subtitleConfigurations = mutableListOf<List<MediaItem.SubtitleConfiguration>>()

    /** The metadata of each loaded media item, in order; this is what a system controller sees. */
    val mediaMetadatas = mutableListOf<MediaMetadata?>()

    private var currentTrackParameters = TrackSelectionParameters.DEFAULT

    private var playing = false
    private var mediaItems: List<MediaItem> = emptyList()

    /** Modelled platform audio focus: true while a call (or another app) holds it. */
    private var callActive = false

    /** True while playback is held back by that call. */
    private var suppressed = false

    /**
     * Whether the loaded item reports a seekable window, the way Media3 answers for the item that is
     * playing. True by default, because nearly every test seeks an ordinary film; a test that needs
     * an unseekable stream turns it off and the controller must then refuse the seek.
     */
    var seekable: Boolean = true

    override fun getState(): State {
        val builder = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setTrackSelectionParameters(currentTrackParameters)
            .setPlaybackSuppressionReason(
                if (suppressed) {
                    Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
                } else {
                    Player.PLAYBACK_SUPPRESSION_REASON_NONE
                },
            )
            .setPlaybackState(
                when {
                    mediaItems.isEmpty() -> Player.STATE_IDLE
                    ended -> Player.STATE_ENDED
                    else -> playbackStateOverride ?: Player.STATE_READY
                },
            )
            .setContentPositionMs(reportedPositionMs)
        if (mediaItems.isNotEmpty()) {
            // Media3 rejects a READY state without a playlist entry.
            builder.setPlaylist(
                mediaItems.map { item ->
                    MediaItemData.Builder(item.mediaId)
                        .setMediaItem(item)
                        .setDurationUs(
                            if (durationMs > 0) durationMs * 1_000L else C.TIME_UNSET,
                        )
                        // Media3's own seekability for the item: `isCurrentMediaItemSeekable` reads
                        // the timeline window, which is built from this flag.
                        .setIsSeekable(seekable)
                        .build()
                },
            )
            builder.setCurrentMediaItemIndex(mediaItems.lastIndex)
        }
        return builder.build()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        this.mediaItems = mediaItems
        lastMediaItems = mediaItems.size
        setMediaItemCalls++
        mediaStartPositions += startPositionMs
        mediaUris += mediaItems.firstOrNull()?.localConfiguration?.uri?.toString()
        subtitleConfigurations += mediaItems.firstOrNull()?.localConfiguration?.subtitleConfigurations.orEmpty()
        mediaMetadatas += mediaItems.firstOrNull()?.mediaMetadata
        return Futures.immediateVoidFuture()
    }

    override fun handleSetTrackSelectionParameters(
        parameters: TrackSelectionParameters,
    ): ListenableFuture<*> {
        trackSelectionParameters += parameters
        currentTrackParameters = parameters
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        prepared = true
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        seekPositions += positionMs
        // A real player leaves ENDED behind when it is seeked back into the media. The position is
        // deliberately left alone: tests move it with [moveTo] when they want the player to follow
        // the seek, exactly as they did before this fake learned about durations.
        ended = false
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        playWhenReadyCalls += playWhenReady
        // A play request made while a call holds focus is denied, exactly as the platform denies it:
        // the player stays suppressed and plays when the focus comes back.
        playing = playWhenReady && !callActive
        suppressed = playWhenReady && callActive
        return Futures.immediateVoidFuture()
    }

    /**
     * Tells listeners that the state changed. A real player does that by itself; the fake computes
     * its state on demand, so a test that needs listener callbacks (the media notification) has to
     * say when the change happened.
     */
    fun publishState() {
        invalidateState()
    }

    /** True once a test has let the stream run to its end. */
    private var ended = false

    /** Whether the player is still at the end of the media, as Media3 would report it. */
    val isEnded: Boolean get() = ended

    /** The stream played to the end, as a real player reports when a film finishes. */
    fun finish() {
        ended = true
        playing = false
        invalidateState()
    }

    /** Moves the reported playback position (a real player advances on its own). */
    fun moveTo(positionMs: Long) {
        reportedPositionMs = positionMs
        invalidateState()
    }

    /** A call (or another app) takes audio focus: the platform pauses playback. */
    fun startCall() {
        callActive = true
        if (playing) {
            playing = false
            suppressed = true
        }
        invalidateState()
    }

    /** The call ends and focus returns: the platform resumes a suppressed player by itself. */
    fun endCall() {
        callActive = false
        if (suppressed) {
            suppressed = false
            playing = true
        }
        invalidateState()
    }

    override fun handleSetAudioAttributes(
        audioAttributes: AudioAttributes,
        handleAudioFocus: Boolean,
    ): ListenableFuture<*> {
        audioFocusHandled = handleAudioFocus
        return Futures.immediateVoidFuture()
    }

    /**
     * `PlayerView` hands its surface to the player as soon as it is attached. A real player stores
     * it; the fake only has to accept it, otherwise `SimpleBasePlayer` throws.
     */
    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> =
        Futures.immediateVoidFuture()

    override fun handleStop(): ListenableFuture<*> {
        onStop?.invoke()
        stopCalled = true
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        releaseCalled = true
        releaseCalls++
        return Futures.immediateVoidFuture()
    }
}
