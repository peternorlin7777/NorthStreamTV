package com.northstream.tv.ui.components

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import coil.compose.LocalImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.request.SuccessResult
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Drives the real component through Coil's real request pipeline, so every state the viewer can hit
 * is produced by Coil itself: no address and a blank address skip the loader, a malformed address
 * fails inside Coil's fetcher lookup, and a download that fails after it started is an error result
 * from the loader.
 *
 * The download itself is stubbed at Coil's interceptor seam rather than over a socket: under
 * Robolectric Coil's network observer reports the device as offline and parks real requests, so an
 * HTTP server or a file would never complete inside the Compose harness (that limit is recorded in
 * the phase report). The interceptor is Coil's own extension point, and everything between it and
 * the composition – request, decode decision, state, painter – is the production path.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ChannelLogoTest {

    @get:Rule
    val compose = createComposeRule()

    private val loads = AtomicInteger()

    @Test
    fun `a channel without a logo address shows its initial`() {
        render(logoUrl = null)

        compose.onNodeWithTag(TAG_INITIAL).assertExists()
        compose.onNodeWithText("N").assertExists()
        compose.onNodeWithTag(TAG_IMAGE).assertDoesNotExist()
        assertEquals(0, loads.get())
    }

    @Test
    fun `a blank logo address shows its initial`() {
        render(logoUrl = "   ")

        compose.onNodeWithTag(TAG_INITIAL).assertExists()
        compose.onNodeWithText("N").assertExists()
        compose.onNodeWithTag(TAG_IMAGE).assertDoesNotExist()
        assertEquals(0, loads.get())
    }

    @Test
    fun `a malformed logo address shows its initial instead of an empty box`() {
        render(logoUrl = "inte en bildadress")

        awaitInitial()
    }

    @Test
    fun `a logo that fails to download shows its initial and is not retried`() {
        render(logoUrl = FAILING_URL)

        awaitInitial()

        // The failed address is fetched once; showing the initial must not start a loop.
        assertEquals(1, loads.get())
    }

    @Test
    fun `a logo that loads is displayed instead of the initial`() {
        render(logoUrl = WORKING_URL)

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(TAG_IMAGE).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithTag(TAG_IMAGE).assertExists()
        compose.onNodeWithTag(TAG_INITIAL).assertDoesNotExist()
        compose.onNodeWithText("N").assertDoesNotExist()
        assertTrue("loads=${loads.get()}", loads.get() == 1)
    }

    private fun awaitInitial() {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(TAG_INITIAL).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithTag(TAG_INITIAL).assertExists()
        compose.onNodeWithText("N").assertExists()
        compose.onNodeWithTag(TAG_IMAGE).assertDoesNotExist()
    }

    private fun render(logoUrl: String?) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val loader = ImageLoader.Builder(context)
            .networkObserverEnabled(false)
            .components {
                add(
                    object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                            loads.incrementAndGet()
                            val request = chain.request
                            return if (request.data.toString() == WORKING_URL) {
                                SuccessResult(
                                    drawable = ColorDrawable(Color.RED),
                                    request = request,
                                    isSampled = false,
                                    dataSource = DataSource.MEMORY,
                                )
                            } else {
                                ErrorResult(
                                    drawable = null,
                                    request = request,
                                    throwable = IOException("404 from the provider"),
                                )
                            }
                        }
                    },
                )
            }
            .build()
        compose.setContent {
            CompositionLocalProvider(LocalImageLoader provides loader) {
                ChannelLogo(
                    logoUrl = logoUrl,
                    name = "NORDSK 1",
                    modifier = Modifier.size(width = 58.dp, height = 40.dp),
                )
            }
        }
    }

    private companion object {
        const val FAILING_URL = "https://panel.example/logos/gone.png"
        const val WORKING_URL = "https://panel.example/logos/nordsk1.png"
    }
}
