package com.northstream.tv.playback

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import com.northstream.tv.data.model.Movie
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.playback.PlaybackRequest
import com.northstream.tv.data.playback.PlaybackRequests
import com.northstream.tv.data.playback.SubtitleSource
import com.northstream.tv.playback.internal.ExoPlaybackEngine
import com.northstream.tv.ui.RecordingPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Track selection at the engine level: what the overlay is offered, what a choice turns into on the
 * player, and what happens to that choice when the stream changes underneath it.
 *
 * The track snapshots are handed to the engine the same way Media3 delivers them, so these tests
 * exercise the real mapping from `Tracks` to [PlaybackTrack] and the real
 * `TrackSelectionParameters` that a viewer's choice produces.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TrackSelectionTest {

    private val source = PlaylistSource(
        id = "xt",
        name = "Testpanel",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    private val movie = Movie(
        id = "vod_1",
        name = "Film",
        streamUrl = "http://panel.example:8080/movie/testuser/synthetic-pass/1.mp4",
        groupTitle = "Action",
    )

    private var player = RecordingPlayer(Looper.getMainLooper())

    private fun start(request: PlaybackRequest): ExoPlaybackEngine {
        player = RecordingPlayer(Looper.getMainLooper())
        return ExoPlaybackEngine(
            RuntimeEnvironment.getApplication(),
            playerFactory = { player },
        ).also { it.prepare(request, 0L) }
    }

    private fun audioGroup(
        groupId: String,
        formatId: String,
        language: String?,
        label: String? = null,
        channels: Int = 2,
        codec: String = "audio/mp4a-latm",
        selected: Boolean = false,
    ): Tracks.Group {
        val format = Format.Builder()
            .setId(formatId)
            .setSampleMimeType(codec)
            .setLanguage(language)
            .setLabel(label)
            .setChannelCount(channels)
            .build()
        return Tracks.Group(
            TrackGroup(groupId, format),
            /* adaptiveSupported = */ false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(selected),
        )
    }

    private fun textGroup(
        groupId: String,
        formatId: String,
        language: String?,
        selected: Boolean = false,
        forced: Boolean = false,
        mimeType: String = "application/x-subrip",
    ): Tracks.Group {
        val format = Format.Builder()
            .setId(formatId)
            .setSampleMimeType(mimeType)
            .setLanguage(language)
            .setSelectionFlags(if (forced) C.SELECTION_FLAG_FORCED else 0)
            .build()
        return Tracks.Group(
            TrackGroup(groupId, format),
            /* adaptiveSupported = */ false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(selected),
        )
    }

    private fun tracks(vararg groups: Tracks.Group) = Tracks(groups.toList())

    private fun lastParameters() = player.trackSelectionParameters.last()

    @Test
    fun `content with several audio tracks lists all of them`() {
        val engine = start(PlaybackRequests.movie(movie))

        engine.publishTracks(
            tracks(
                audioGroup("g-swe", "swe", "swe", selected = true),
                audioGroup("g-eng", "eng", "eng", channels = 6, codec = "audio/ac3"),
            ),
        )

        val audio = engine.state.value.audioTracks
        assertEquals(2, audio.size)
        // Media3 normalises a 3-letter container code to its 2-letter form on the way in.
        assertEquals(listOf("sv", "en"), audio.map { it.language })
        assertEquals(listOf("audio/mp4a-latm", "audio/ac3"), audio.map { it.codec })
        assertEquals(listOf(2, 6), audio.map { it.channelCount })
        assertEquals("the default track is the selected one", listOf(true, false), audio.map { it.isSelected })
        assertTrue(audio.all { it.kind == TrackKind.AUDIO })
    }

    @Test
    fun `an unsupported track is never offered`() {
        val engine = start(PlaybackRequests.movie(movie))
        val format = Format.Builder()
            .setId("dts")
            .setSampleMimeType("audio/vnd.dts")
            .build()
        val unsupported = Tracks.Group(
            TrackGroup("g-dts", format),
            false,
            intArrayOf(C.FORMAT_UNSUPPORTED_TYPE),
            booleanArrayOf(false),
        )

        engine.publishTracks(tracks(unsupported, audioGroup("g-swe", "swe", "swe")))

        assertEquals(listOf("swe"), engine.state.value.audioTracks.map { it.id })
    }

    @Test
    fun `choosing another audio track overrides the default one`() {
        val engine = start(PlaybackRequests.movie(movie))
        engine.publishTracks(
            tracks(
                audioGroup("g-swe", "swe", "swe", selected = true),
                audioGroup("g-eng", "eng", "eng"),
            ),
        )

        engine.selectAudioTrack("eng")

        val override = lastParameters().overrides.values.singleOrNull()
        assertEquals("g-eng", override?.mediaTrackGroup?.id)
        assertEquals(listOf(0), override?.trackIndices)
        assertFalse(
            "audio must stay enabled when another track is chosen",
            lastParameters().disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO),
        )
    }

    @Test
    fun `subtitles can be turned off and on again`() {
        val engine = start(PlaybackRequests.movie(movie))
        engine.publishTracks(
            tracks(
                audioGroup("g-swe", "swe", "swe", selected = true),
                textGroup("g-sub", "sub-swe", "swe", selected = true),
            ),
        )

        engine.selectTextTrack(null)

        assertTrue(
            "turning subtitles off must disable the whole text type",
            lastParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT),
        )
        assertTrue("no text override may survive", lastParameters().overrides.isEmpty())

        engine.selectTextTrack("sub-swe")

        assertFalse(lastParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
        assertEquals("g-sub", lastParameters().overrides.values.single().mediaTrackGroup.id)
    }

    @Test
    fun `content without subtitles has nothing to enable`() {
        val engine = start(PlaybackRequests.movie(movie))
        engine.publishTracks(tracks(audioGroup("g-swe", "swe", "swe", selected = true)))

        assertTrue(engine.state.value.textTracks.isEmpty())
        assertFalse(engine.state.value.subtitlesEnabled)

        val before = player.trackSelectionParameters.size
        engine.selectTextTrack("does-not-exist")

        assertEquals("an unknown subtitle id must do nothing", before, player.trackSelectionParameters.size)
    }

    @Test
    fun `a channel change replaces the track list`() {
        val engine = start(PlaybackRequests.movie(movie))
        engine.publishTracks(
            tracks(
                audioGroup("g-old", "old-audio", "swe"),
                textGroup("g-old-sub", "old-sub", "swe"),
            ),
        )

        engine.prepare(PlaybackRequests.movie(movie.copy(id = "vod_2")), 0L)
        engine.publishTracks(tracks(audioGroup("g-new", "new-audio", "eng")))

        assertEquals(listOf("new-audio"), engine.state.value.audioTracks.map { it.id })
        assertTrue("the previous channel's subtitles must disappear", engine.state.value.textTracks.isEmpty())
    }

    @Test
    fun `a track choice is not carried into the next stream`() {
        val engine = start(PlaybackRequests.movie(movie))
        engine.publishTracks(tracks(audioGroup("g-old", "old-audio", "swe")))

        engine.selectAudioTrack("old-audio")
        assertEquals("the choice reaches the player", 1, lastParameters().overrides.size)

        engine.prepare(PlaybackRequests.movie(movie.copy(id = "vod_2")), 0L)

        val reset = lastParameters()
        assertTrue("no audio override may follow a channel change", reset.overrides.isEmpty())
        assertFalse(
            "subtitles must not stay disabled for the next stream",
            reset.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT),
        )

        val applied = player.trackSelectionParameters.size
        engine.publishTracks(tracks(audioGroup("g-new", "new-audio", "eng")))
        engine.selectAudioTrack("old-audio")

        assertEquals("a stale id must not be applied to the new stream", applied, player.trackSelectionParameters.size)
    }

    @Test
    fun `a format fallback keeps the viewer's choice`() {
        val engine = start(PlaybackRequests.movie(movie))
        engine.publishTracks(tracks(audioGroup("g-swe", "swe", "swe")))

        engine.selectAudioTrack("swe")
        val applied = player.trackSelectionParameters.size

        // A reconnect or a new candidate reloads the stream, not the preferences.
        engine.handleFatalError(
            androidx.media3.common.PlaybackException(
                "bad manifest",
                null,
                androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            ),
        )

        assertEquals(applied, player.trackSelectionParameters.size)
    }

    @Test
    fun `selecting a track never reloads or seeks the stream`() {
        val engine = start(PlaybackRequests.movie(movie))
        engine.publishTracks(
            tracks(
                audioGroup("g-swe", "swe", "swe", selected = true),
                audioGroup("g-eng", "eng", "eng"),
                textGroup("g-sub", "sub-swe", "swe"),
            ),
        )
        val loads = player.setMediaItemCalls
        val playCalls = player.playWhenReadyCalls.size

        engine.selectAudioTrack("eng")
        engine.selectTextTrack("sub-swe")
        engine.selectTextTrack(null)

        assertEquals("no second load may happen", loads, player.setMediaItemCalls)
        assertEquals("no extra play command may be sent", playCalls, player.playWhenReadyCalls.size)
        assertTrue("nothing may be re-seeked", player.seekPositions.isEmpty())
    }

    @Test
    fun `external subtitle files are side-loaded with the stream`() {
        val request = PlaybackRequests.movie(movie).copy(
            externalSubtitles = listOf(
                SubtitleSource(url = "http://panel.example/sv.srt", language = "sv"),
                SubtitleSource(
                    url = "http://panel.example/en.vtt",
                    language = "en",
                    mimeType = "text/vtt",
                ),
            ),
        )

        val engine = start(request)
        val loaded = player.subtitleConfigurations.last()

        assertEquals(2, loaded.size)
        assertEquals(listOf("sv", "en"), loaded.map { it.language })
        assertEquals(listOf("application/x-subrip", "text/vtt"), loaded.map { it.mimeType })
        assertEquals(listOf("external-sub-0", "external-sub-1"), loaded.map { it.id })

        engine.publishTracks(
            tracks(
                audioGroup("g-swe", "swe", "swe", selected = true),
                textGroup("external-sub-0", "external-sub-0", "sv", selected = true),
            ),
        )

        val subtitle = engine.state.value.textTracks.single()
        assertTrue("side-loaded subtitles must be marked as external", subtitle.isExternal)
        assertTrue(engine.state.value.subtitlesEnabled)
    }

    @Test
    fun `a stream without external subtitles loads a plain media item`() {
        start(PlaybackRequests.movie(movie))

        assertTrue(player.subtitleConfigurations.last().isEmpty())
    }

    @Test
    fun `forced subtitles are labelled as forced`() {
        val engine = start(PlaybackRequests.movie(movie))

        engine.publishTracks(tracks(textGroup("g-sub", "sub", "swe", forced = true)))

        assertTrue(engine.state.value.textTracks.single().isForced)
    }

    @Test
    fun `track ids stay unique when the container repeats them`() {
        val engine = start(PlaybackRequests.movie(movie))

        engine.publishTracks(
            tracks(
                audioGroup("g1", "same-id", "swe"),
                audioGroup("g2", "same-id", "eng"),
            ),
        )

        val ids = engine.state.value.audioTracks.map { it.id }
        assertEquals("both tracks must be listed", 2, ids.size)
        assertEquals("the ids must be distinguishable", 2, ids.distinct().size)
        assertTrue("the repeated id must be made unique, was $ids", ids.any { it.endsWith("#1-0") })
    }
}
