package com.desarrollodroide.data.website

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArticleExtractorTest {
    @Test
    fun `keeps article text and embeds supported images without remote dependencies`() = runBlocking {
        val paragraph = "The archive includes an interview with the local history society and excerpts from several letters about the first railway station."
        val page = Jsoup.parse(
            """
            <main><nav>Navigation menu</nav>
            <article><h2>Railway heritage</h2><p>$paragraph</p>
            <script>discard this script</script>
            <form><input name="email"></form>
            <figure><img src="/photo.png" onload="discard this attribute"><figcaption>Station photo</figcaption></figure>
            <img src="/missing.png">
            <a href="/reference">Reference</a><a href="mailto:editor@example.com">Contact</a>
            </article></main>
            """.trimIndent(),
            "https://example.com/archive/page",
        )
        val downloads = mutableListOf<String>()
        val saved = Jsoup.parseBodyFragment(ArticleExtractor.extract(page) { url ->
            downloads += url.toString()
            if (url.encodedPath == "/photo.png") "image/png" to byteArrayOf(1, 2, 3) else null
        })
        assertEquals(listOf("https://example.com/photo.png", "https://example.com/missing.png"), downloads)
        assertTrue(paragraph in saved.text())
        assertFalse("Navigation menu" in saved.text())
        assertTrue(saved.select("script,form,[onload]").isEmpty())
        assertEquals("data:image/png;base64,AQID", saved.select("img").single().attr("src"))
        assertEquals("https://example.com/reference", saved.select("a[href]").single().attr("href"))
    }

    @Test
    fun `rejects pages with no substantial article`() = runBlocking {
        val page = Jsoup.parse("<main><h1>Archive menu</h1><p>Select a topic.</p></main>", "https://example.com")
        assertFailsWith<WebsiteUnavailable> { ArticleExtractor.extract(page) { null } }
        Unit
    }
}
