package com.northstream.tv.data.xtream

import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.SourceType
import java.io.File
import java.io.FileInputStream

/**
 * Standalone entry point for [XtreamCatalogMemoryTest].
 *
 * It parses a synthetic movie catalog in a fresh JVM with a small heap. That is as close as a
 * JVM test can get to the cheap TV box that ran out of memory: the old "read the whole body,
 * build the whole JSON tree" approach cannot finish in this heap, while the streaming parser can.
 *
 * Usage: `CatalogHeapProbeKt <movieCount> [--legacy]`
 * `--legacy` reproduces the previous behaviour and is used to document the failure, not by the
 * committed assertions.
 */
fun main(args: Array<String>) {
    val count = args.getOrNull(0)?.toIntOrNull() ?: 12_000
    val legacy = args.contains("--legacy")
    val source = PlaylistSource(
        id = "probe",
        name = "Probe",
        type = SourceType.XTREAM,
        url = "http://panel.example:8080",
        username = "testuser",
        password = "synthetic-pass",
    )

    val file = File.createTempFile("xtream-catalog-probe", ".json")
    try {
        SyntheticCatalog.write(file, count)
        val categories = SyntheticCatalog.categories

        val movies = if (legacy) {
            // The previous production path: whole response as String, then a full JSON tree.
            val body = FileInputStream(file).use { it.readBytes().toString(Charsets.UTF_8) }
            XtreamParser.parseMovies(body, source, categories)
        } else {
            FileInputStream(file).use { input ->
                XtreamParser.parseMovies(input, source, categories)
            }
        }

        check(movies.size == count) { "expected $count movies but parsed ${movies.size}" }
        check(movies.first().name.isNotBlank()) { "first movie lost its name" }

        System.gc()
        Thread.sleep(200)
        val runtime = Runtime.getRuntime()
        val retainedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        println(
            "OK movies=${movies.size} jsonBytes=${file.length()} " +
                "maxHeapMb=${runtime.maxMemory() / (1024 * 1024)} retainedAfterParseMb=$retainedMb",
        )
    } finally {
        file.delete()
    }
}
