package com.northstream.tv.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.northstream.tv.data.http.HttpFetcher
import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import com.northstream.tv.data.xtream.XtreamApi
import com.northstream.tv.data.xtream.XtreamException
import com.northstream.tv.data.xtream.XtreamLoginDraft
import com.northstream.tv.data.xtream.XtreamLoginField
import com.northstream.tv.data.xtream.XtreamLoginValidator
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Errors leave the data layer as [UserMessage] values, so the same failure must read English on a
 * device using the default locale and Swedish on a device using `values-sv`. These tests resolve
 * the exact objects the repositories produce, under both qualifiers.
 */
@RunWith(RobolectricTestRunner::class)
class LocalizedErrorsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    @Config(qualifiers = "en")
    fun `a data layer network error is English by default`() = runBlocking {
        assertEquals("The server answered HTTP 503.", serverError().resolve(context))
    }

    @Test
    @Config(qualifiers = "sv")
    fun `a data layer network error is Swedish under the sv qualifier`() = runBlocking {
        assertEquals("Servern svarade HTTP 503.", serverError().resolve(context))
    }

    @Test
    @Config(qualifiers = "en")
    fun `a login validation error is English by default`() {
        assertEquals(
            "Enter a server address, for example http://panel.example:8080.",
            validationError().resolve(context),
        )
    }

    @Test
    @Config(qualifiers = "sv")
    fun `a login validation error is Swedish under the sv qualifier`() {
        assertEquals(
            "Ange serveradress, t.ex. http://panel.example:8080.",
            validationError().resolve(context),
        )
    }

    /** Fetches through the real Xtream client against a server that answers 503. */
    private suspend fun serverError(): UserMessage {
        val server = MockWebServer()
        server.start()
        return try {
            // Always 503: the network layer retries a server error, and every attempt must answer
            // the same so the test checks the message rather than the retry count.
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().setResponseCode(503)
            }
            val source = PlaylistSource(
                id = "localized",
                name = "Localized",
                type = SourceType.XTREAM,
                url = server.url("/").toString(),
                username = "testuser",
                password = "synthetic-pass",
            )
            try {
                XtreamApi(HttpFetcher()).accountInfo(source)
                error("Expected XtreamException")
            } catch (expected: XtreamException) {
                expected.userMessage
            }
        } finally {
            server.shutdown()
        }
    }

    private fun validationError(): UserMessage =
        XtreamLoginValidator.validate(
            XtreamLoginDraft(server = "  ", username = "testuser", password = "synthetic-pass"),
        ).errors.getValue(XtreamLoginField.SERVER)
}
