package com.northstream.tv.data.xtream

import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Memory regression guard for the movie catalog.
 *
 * The catalog is parsed in a separate JVM with a 40 MB heap. A 12 000 movie answer is about
 * 3.5 MB of JSON; the old implementation expanded it into a String plus a full JSON tree at
 * once, which cannot fit in that heap (the exact failure users saw). The streaming parser keeps
 * only one element at a time, so it must complete comfortably.
 *
 * This is a JVM measurement, not an Android device profile; the device still needs a real run
 * (see README) but a regression that reintroduces whole-body buffering fails here.
 */
class XtreamCatalogMemoryTest {

    @Test
    fun `a twelve thousand movie catalog fits in a 40 MB heap`() {
        val result = runProbe(heap = "40m", movies = 12_000, extraArgs = emptyList())
        println(result.output)

        assertEquals("probe failed:\n${result.output}", 0, result.exitCode)
        assertTrue(result.output, result.output.contains("OK movies=12000"))
    }

    @Test
    fun `the previous whole body approach is what this guard protects against`() {
        // Documents the root cause: the same catalog, same heap, old parsing strategy. If this
        // ever starts succeeding the guard heap should simply be lowered.
        val result = runProbe(heap = "40m", movies = 12_000, extraArgs = listOf("--legacy"))
        println(result.output)

        assertTrue(
            "legacy parsing unexpectedly succeeded, output:\n${result.output}",
            result.exitCode != 0,
        )
    }

    private data class ProbeResult(val exitCode: Int, val output: String)

    private fun runProbe(heap: String, movies: Int, extraArgs: List<String>): ProbeResult {
        val java = File(System.getProperty("java.home"), "bin/java").absolutePath
        val command = mutableListOf(
            java,
            "-Xmx$heap",
            "-cp",
            System.getProperty("java.class.path"),
            "com.northstream.tv.data.xtream.CatalogHeapProbeKt",
            movies.toString(),
        )
        command += extraArgs

        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertTrue("probe did not finish in time", process.waitFor(120, TimeUnit.SECONDS))
        return ProbeResult(process.exitValue(), output.takeLast(4_000))
    }
}
