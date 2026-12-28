package com.desarrollodroide.data.backup

import com.desarrollodroide.data.website.ArticleExtractor
import com.google.gson.JsonObject
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BookmarkFilesTest {
    @Test
    fun `a truncated ZIP with all local entries cannot be restored`() {
        val output = ByteArrayOutputStream()
        val original = PortableLibrary(listOf(PortableBookmark("https://example.com/", article = "<p>Saved article</p>")))
        BookmarkFiles.write(output, BookmarkFileFormat.ZIP, original)
        val bytes = output.toByteArray()
        assertEquals(original.bookmarks, BookmarkFiles.read(bytes.inputStream()).second.bookmarks)
        assertThrows(ZipException::class.java) {
            BookmarkFiles.read(bytes.copyOf(bytes.size - 22).inputStream())
        }
    }

    @Test
    fun `checks the CRC of ZIP entries even when their lengths match`() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            val entries = mapOf(
                "manifest.json" to """{"format":"shiori-standalone","version":1}""",
                "bookmarks.json" to """{"format":"shiori-standalone","version":1,"bookmarks":[{"url":"https://example.com/","article":"articles/1.html"}]}""",
                "tags.json" to "[]",
                "settings.json" to "{}",
                "articles/1.html" to "<p>article-crc-test</p>",
            )
            for ((name, value) in entries) {
                val data = value.encodeToByteArray()
                zip.putNextEntry(ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = data.size.toLong()
                    crc = CRC32().apply { update(data) }.value
                })
                zip.write(data)
                zip.closeEntry()
            }
        }
        val bytes = output.toByteArray()
        assertEquals("<p>article-crc-test</p>", BookmarkFiles.read(bytes.inputStream()).second.bookmarks.single().article)
        val marker = "article-crc-test".encodeToByteArray()
        val start = bytes.indices.first { i ->
            i + marker.size <= bytes.size && bytes.copyOfRange(i, i + marker.size).contentEquals(marker)
        }
        bytes[start] = 'x'.code.toByte()
        assertThrows(IllegalArgumentException::class.java) { BookmarkFiles.read(bytes.inputStream()) }
    }

    @Test
    fun `a large library round trips from a short-reading provider`() {
        val article = "<p>" + "Offline reading from a large collection. ".repeat(1200) + "</p>"
        val original = PortableLibrary((1..20_000).map { index ->
            PortableBookmark(
                url = "https://example.com/$index",
                title = "Bookmark $index",
                tags = listOf("Reading", "Shelf ${index % 127}"),
                article = article.takeIf { index % 40 == 0 },
            )
        })
        val output = ByteArrayOutputStream()
        BookmarkFiles.write(output, BookmarkFileFormat.ZIP, original)
        val input = object : FilterInputStream(output.toByteArray().inputStream()) {
            private var firstRead = true

            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                val chunkSize = if (firstRead) 1 else 179
                firstRead = false
                return super.read(bytes, offset, minOf(length, chunkSize))
            }

            override fun available() = 0
        }
        assertEquals(original.bookmarks, BookmarkFiles.read(input).second.bookmarks)
    }

    @Test
    fun `imports Shiori server's Netscape export layout`() {
        // The markup follows go-shiori/shiori's internal/cmd/export.go.
        val html = """
            <!DOCTYPE NETSCAPE-Bookmark-file-1><META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8"><TITLE>Bookmarks</TITLE><H1>Bookmarks</H1><DL>
            <DT><A HREF="https://example.com/reading" ADD_DATE="1700000000" LAST_MODIFIED="1700000000" TAGS="news,Reading">Arts &amp; culture</A>
            <DT><A HREF="https://example.org/" ADD_DATE="1700000001" LAST_MODIFIED="1700000001" TAGS="">Shiori export</A>
            </DL>
        """.trimIndent()
        val (format, library) = BookmarkFiles.read(html.byteInputStream())
        assertEquals(BookmarkFileFormat.HTML, format)
        assertEquals(2, library.bookmarks.size)
        with(library.bookmarks.first()) {
            assertEquals("https://example.com/reading", url)
            assertEquals("Arts & culture", title)
            assertEquals(listOf("news", "Reading"), tags)
            assertEquals("2023-11-14 22:13:20", created)
            assertEquals(created, modified)
        }
    }

    @Test
    fun `imports nested browser folders and skips bookmarklets`() {
        val html = """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <DL><p><DT><H3>Reading</H3>
              <DL><p><DT><H3>Science</H3>
                <DL><p><DT><A HREF="https://example.com">Articles</A>
                <DT><A HREF="javascript:void(0)">Bookmarklet</A>
                </DL><p>
              </DL><p>
            </DL><p>
        """.trimIndent()
        val library = BookmarkFiles.read(html.byteInputStream()).second
        assertEquals(1, library.skipped)
        assertEquals(setOf("Reading", "Science"), library.bookmarks.single().tags.toSet())
    }

    @Test
    fun `HTML export escapes titles URLs tags and descriptions`() {
        val bookmark = PortableBookmark(
            url = "https://example.com/?a=1&b=2", title = "A < B & C",
            excerpt = "A & B", tags = listOf("Read & keep"), created = "2024-01-02 03:04:05",
        )
        val library = roundTrip(BookmarkFileFormat.HTML, PortableLibrary(listOf(bookmark)))
        assertEquals(bookmark, library.bookmarks.single())
    }

    @Test
    fun `JSON keeps metadata and ZIP keeps both payloads and settings`() {
        val image = byteArrayOf(1, 2, 3)
        val bookmark = PortableBookmark(
            url = "https://example.com/", author = "Author", tags = listOf("Tagged"),
            article = "<p>A saved article</p>", image = image,
        )
        val original = PortableLibrary(
            listOf(bookmark), listOf("Tagged", "Unused"),
            JsonObject().apply { addProperty("compactView", true) },
        )
        val json = roundTrip(BookmarkFileFormat.JSON, original)
        assertEquals(bookmark.copy(article = null, image = null), json.bookmarks.single())
        assertEquals(original.tags, json.tags)
        assertNull(json.settings)
        val zip = roundTrip(BookmarkFileFormat.ZIP, original)
        assertEquals(bookmark.article, zip.bookmarks.single().article)
        assertArrayEquals(image, zip.bookmarks.single().image)
        assertEquals(original.settings, zip.settings)
        assertEquals(original.tags, zip.tags)
    }

    @Test
    fun `rejects unexpected ZIP paths and unknown backup versions`() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use {
            it.putNextEntry(ZipEntry("../bookmarks.json"))
            it.write(byteArrayOf(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BookmarkFiles.read(bytes.toByteArray().inputStream())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BookmarkFiles.read("""{"format":"shiori-standalone","version":2,"bookmarks":[]}""".byteInputStream())
        }
    }

    @Test
    fun `native backups retain FTP links and count unsupported bookmark types`() {
        val ftp = PortableBookmark("ftp://example.com/archive")
        val unsupported = PortableBookmark("javascript:void(0)")
        val result = roundTrip(BookmarkFileFormat.ZIP, PortableLibrary(listOf(ftp, unsupported)))
        assertEquals(listOf(ftp), result.bookmarks)
        assertEquals(1, result.skipped)
    }

    @Test
    fun `restored articles retain embedded raster images and remove active content`() {
        val png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jC6sAAAAASUVORK5CYII="
        val restored = ArticleExtractor.sanitizeRestoredHtml(
            """<p onclick="evil()">Text</p><script>evil()</script>
               <img src="data:image/png;base64,$png"><img src="https://example.com/tracker">
               <img src="data:image/svg+xml;base64,PHN2Zy8+"><a href="javascript:evil()">Bad</a>""",
        )
        assertTrue(restored.contains("data:image/png;base64,$png"))
        assertTrue(restored.contains("Text"))
        assertFalse(listOf("evil", "tracker", "svg+xml").any(restored::contains))
    }

    private fun roundTrip(format: BookmarkFileFormat, library: PortableLibrary): PortableLibrary {
        val output = ByteArrayOutputStream()
        BookmarkFiles.write(output, format, library)
        return BookmarkFiles.read(output.toByteArray().inputStream()).also {
            assertEquals(format, it.first)
        }.second
    }
}
