package com.northstream.tv.playback.internal

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultAllocator
import com.northstream.tv.playback.PlaybackProfile

/**
 * A [LoadControl] whose buffer policy can be changed while the player is running.
 *
 * Media3 1.4.1 offers no `ExoPlayer.setLoadControl`, and a `LoadControl` is otherwise fixed when
 * the player is built - which would mean rebuilding the player to switch a channel between the zap
 * and stable profiles. That is exactly what must not happen: a new player would drop the surface,
 * the audio focus and the position.
 *
 * The control therefore owns one [DefaultAllocator] (so the memory pool survives a profile change)
 * and forwards every call to a [DefaultLoadControl] built for the active profile. Swapping that
 * delegate mid-playback is safe because `DefaultLoadControl` derives its decision from the
 * parameters handed to it on each call; the only state it keeps is the allocator, which is shared.
 */
@UnstableApi
class ProfileLoadControl(
    profile: PlaybackProfile = PlaybackProfile.STABLE,
) : LoadControl {

    private val allocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)

    @Volatile
    private var delegate: DefaultLoadControl = build(profile, allocator)

    /** The active policy. Assigning a different profile takes effect on the next load decision. */
    @Volatile
    var profile: PlaybackProfile = profile
        set(value) {
            if (field == value) return
            field = value
            delegate = build(value, allocator)
        }

    override fun getAllocator(): Allocator = allocator

    override fun onPrepared(playerId: PlayerId) = delegate.onPrepared(playerId)

    override fun onTracksSelected(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        renderers: Array<Renderer>,
        trackGroups: TrackGroupArray,
        trackSelections: Array<ExoTrackSelection>,
    ) = delegate.onTracksSelected(
        playerId,
        timeline,
        mediaPeriodId,
        renderers,
        trackGroups,
        trackSelections,
    )

    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long =
        delegate.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean =
        delegate.retainBackBufferFromKeyframe(playerId)

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
        delegate.shouldContinueLoading(parameters)

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
        delegate.shouldStartPlayback(parameters)

    private fun build(profile: PlaybackProfile, allocator: DefaultAllocator): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setAllocator(allocator)
            .setBufferDurationsMs(
                profile.minBufferMs,
                profile.maxBufferMs,
                profile.bufferForPlaybackMs,
                profile.bufferForPlaybackAfterRebufferMs,
            )
            .build()
}
