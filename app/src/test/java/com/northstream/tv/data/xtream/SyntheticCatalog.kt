package com.northstream.tv.data.xtream

import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.io.Writer
import com.northstream.tv.data.model.Category
import com.northstream.tv.data.model.StreamKind

/**
 * Generates a realistic `get_vod_streams` answer.
 *
 * The catalog is written record by record so tests never have to build one huge string, and the
 * fields mirror what real panels return (including the optional and oddly typed ones).
 */
internal object SyntheticCatalog {

    private const val CATEGORY_ACTION = "17"
    private const val CATEGORY_COMEDY = "4"

    val categories: List<Category> = XtreamParser.parseCategories(
        """[
            {"category_id":"$CATEGORY_ACTION","category_name":"Action","parent_id":0},
            {"category_id":"$CATEGORY_COMEDY","category_name":"Komedi","parent_id":0}
        ]""",
        StreamKind.MOVIE,
    )

    /** Writes [count] movies to [file] without materialising the whole document in memory. */
    fun write(file: File, count: Int) {
        BufferedWriter(
            OutputStreamWriter(FileOutputStream(file), Charsets.UTF_8),
            64 * 1024,
        ).use { writer -> writeTo(writer, count) }
    }

    fun asText(count: Int): String {
        val writer = StringWriter()
        writeTo(writer, count)
        return writer.toString()
    }

    fun writeTo(writer: Writer, count: Int) {
        writer.write("[")
        for (index in 1..count) {
            if (index > 1) writer.write(",")
            writer.write(record(index))
        }
        writer.write("]")
    }

    /** Same shape as a real panel entry, with numeric and string ids mixed like providers do. */
    private fun record(index: Int): String {
        val category = if (index % 4 == 0) CATEGORY_COMEDY else CATEGORY_ACTION
        val extension = if (index % 7 == 0) "mkv" else "mp4"
        val streamId = if (index % 2 == 0) "\"$index\"" else index.toString()
        return """{"num":$index,"name":"Testfilm $index","stream_type":"movie",""" +
            """"stream_id":$streamId,"stream_icon":"http://panel.example:8080/images/$index.jpg",""" +
            """"rating":"${7 + index % 3}","rating_5based":${3 + index % 2},"added":"170000000$index",""" +
            """"category_id":"$category","container_extension":"$extension","custom_sid":"",""" +
            """"direct_source":"","is_adult":"0","tmdb_id":"$index","year":"${2000 + index % 20}"}"""
    }
}
