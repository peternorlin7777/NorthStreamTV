package com.northstream.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.northstream.tv.R
import com.northstream.tv.playback.PlaybackTrack
import com.northstream.tv.playback.TrackKind
import com.northstream.tv.playback.VideoScale
import com.northstream.tv.ui.player.PlayerTrackPanel
import com.northstream.tv.ui.theme.NorthStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The panel itself: every choice the viewer has, and that each one is reported upwards exactly once
 * with the value the engine expects.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "sv-w1280dp-h720dp")
class PlayerTrackPanelTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val audioPicks = mutableListOf<String>()
    private val textPicks = mutableListOf<String?>()
    private val scalePicks = mutableListOf<VideoScale>()
    private var closeCount = 0

    private val swedish = PlaybackTrack(
        id = "swe",
        kind = TrackKind.AUDIO,
        language = "swe",
        codec = "audio/mp4a-latm",
        channelCount = 2,
        isSelected = true,
    )

    private val english = PlaybackTrack(
        id = "eng",
        kind = TrackKind.AUDIO,
        language = "eng",
        codec = "audio/ac3",
        channelCount = 6,
    )

    private val swedishText = PlaybackTrack(
        id = "sub-swe",
        kind = TrackKind.TEXT,
        language = "swe",
        codec = "application/x-subrip",
        isSelected = true,
    )

    private fun render(
        audio: List<PlaybackTrack> = listOf(swedish, english),
        text: List<PlaybackTrack> = listOf(swedishText),
        scale: VideoScale = VideoScale.FIT,
    ) {
        compose.setContent {
            NorthStreamTheme {
                Box {
                    val focus = remember { FocusRequester() }
                    PlayerTrackPanel(
                        audioTracks = audio,
                        textTracks = text,
                        videoScale = scale,
                        onSelectAudio = { audioPicks += it },
                        onSelectText = { textPicks += it },
                        onSelectScale = { scalePicks += it },
                        onClose = { closeCount++ },
                        closeFocus = focus,
                        modifier = Modifier,
                    )
                }
            }
        }
    }

    @Test
    fun `every audio track is listed with its details`() {
        render()

        // The language names come from the app's own locale (Swedish for this test), and the
        // details distinguish tracks that share a language.
        compose.onNodeWithTag("track_audio_0")
            .assert(hasText("svenska", substring = true))
            .assert(hasText("AAC", substring = true))
            .assert(hasText("Stereo", substring = true))
        compose.onNodeWithTag("track_audio_1")
            .assert(hasText("5.1", substring = true))
            .assert(hasText("Dolby Digital", substring = true))
    }

    @Test
    fun `choosing an audio track reports its id`() {
        render()

        compose.onNodeWithTag("track_audio_1").performClick()

        assertEquals(listOf("eng"), audioPicks)
    }

    @Test
    fun `subtitles can be switched off and on again`() {
        render()

        compose.onNodeWithTag("track_text_off").performClick()
        compose.onNodeWithTag("track_text_0").performClick()

        assertEquals(listOf(null, "sub-swe"), textPicks)
    }

    @Test
    fun `content without subtitles says so instead of offering a choice`() {
        render(text = emptyList())

        compose.onNodeWithTag("player_no_text_tracks").assertExists()
        compose.onNodeWithTag("track_text_off").assertDoesNotExist()
        compose.onNodeWithTag("track_text_0").assertDoesNotExist()
    }

    @Test
    fun `every picture format is offered and reported`() {
        render()

        compose.onNodeWithTag("scale_fill").performClick()
        compose.onNodeWithTag("scale_zoom").performClick()
        compose.onNodeWithTag("scale_fit").performClick()

        assertEquals(listOf(VideoScale.FILL, VideoScale.ZOOM, VideoScale.FIT), scalePicks)
    }

    @Test
    fun `forced and external subtitles are marked`() {
        val forcedExternal = swedishText.copy(id = "forced", isForced = true, isExternal = true)
        render(text = listOf(forcedExternal))

        val forced = RuntimeEnvironment.getApplication().getString(R.string.player_track_forced)
        val external = RuntimeEnvironment.getApplication().getString(R.string.player_track_external)

        compose.onNodeWithTag("track_text_0")
            .assert(hasText(forced, substring = true))
            .assert(hasText(external, substring = true))
    }

    @Test
    @Config(qualifiers = "sv-w411dp-h891dp")
    fun `the same panel is usable by touch on a phone`() {
        render()

        compose.onNodeWithTag("track_audio_0").performClick()
        compose.onNodeWithTag("track_text_off").performClick()
        compose.onNodeWithTag("scale_zoom").performClick()

        assertEquals(listOf("swe"), audioPicks)
        assertEquals(listOf(null), textPicks)
        assertEquals(listOf(VideoScale.ZOOM), scalePicks)
    }

    @Test
    fun `the panel can be closed`() {
        render()

        compose.onNodeWithTag("btn_close_player_settings").performClick()

        assertEquals(1, closeCount)
    }
}
