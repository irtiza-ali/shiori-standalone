package com.desarrollodroide.data.website

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.jupiter.api.Test
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArticleExtractorTest {
    @Test
    fun `stores static article photos and cover while dropping promotions and failed images`() = runBlocking {
        val paragraph = "The archive includes an interview with the local history society about the first railway station. ".repeat(3)
        val page = Jsoup.parse(
            """
            <meta property="og:image" content="https://example.com/cover.jpg">
            <div class="featured-img-container"><img src="/cover.jpg" class="wp-post-image">
            <div class="caption">Archive cover</div></div>
            <article><div class="entry-content"><p>$paragraph</p>
            <figure><img data-src="/figure.png" src="/placeholder.png" alt="Railway map"><figcaption>Map</figcaption></figure>
            <figure><img src="/motion.gif"><figcaption>Animation caption</figcaption></figure>
            <div class="more-to-explore"><img src="/promo.png"><p>Promotion</p></div>
            <img class="avatar" src="/profile.png"><img width="1" height="1" src="/pixel.png">
            <img src="/missing.png"><img src="/animated.png"><iframe src="/video"></iframe>
            </div></article>
            """.trimIndent(),
            "https://example.com/story/",
        )
        val requested = mutableListOf<String>()
        val png = Base64.getDecoder().decode(PNG)
        val animated = png.copyOf().apply {
            // Replace the first chunk type with the APNG animation-control marker.
            "acTL".encodeToByteArray().copyInto(this, 12)
        }
        val html = ArticleExtractor.extractOffline(page) { url ->
            requested += url.encodedPath
            when (url.encodedPath) {
                "/missing.png" -> null
                "/animated.png" -> animated
                else -> png
            }
        }
        assertEquals(listOf("/cover.jpg", "/figure.png", "/missing.png", "/animated.png"), requested)
        val restored = ArticleExtractor.sanitizeRestoredHtml(html)
        for (forNativeText in listOf(false, true)) {
            val saved = Jsoup.parseBodyFragment(prepareArticleForReading(restored, forNativeText))
            assertEquals(listOf("data:image/png;base64,$PNG", "data:image/png;base64,$PNG"), saved.select("img").eachAttr("src"))
            assertEquals("Railway map", saved.select("img").last()?.attr("alt"))
            assertTrue(saved.text().contains("Archive cover"))
            assertTrue(saved.text().contains(paragraph.trim()))
            assertFalse(saved.text().contains("Promotion"))
        }
    }

    @Test
    fun `keeps article text and captions without embedding images`() = runBlocking {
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
        val saved = Jsoup.parseBodyFragment(ArticleExtractor.extract(page))
        assertTrue(paragraph in saved.text())
        assertFalse("Navigation menu" in saved.text())
        assertTrue(saved.select("script,form,[onload]").isEmpty())
        assertTrue(saved.select("img").isEmpty())
        assertEquals("Station photo", saved.select("figcaption").single().text())
        assertEquals("https://example.com/reference", saved.select("a[href]").single().attr("href"))
    }

    @Test
    fun `removes page controls and related links without losing article text`() = runBlocking {
        val paragraph = "The original archive records several letters describing the construction of the town hall, and the accompanying notes discuss the source documents."
        val page = Jsoup.parse(
            """
            <article><h1>Town hall</h1><h2>Town hall</h2><p>&nbsp;</p>
            <div class="share-buttons"><a href="/share">Share this page</a></div>
            <div role="dialog">Accept cookies</div><button>Play audio</button>
            <p>Listen to this essay</p><p>18 minute listen</p>
            <p>$paragraph</p><div class="related-articles">Browse more stories</div>
            </article>
            """,
        )
        val saved = Jsoup.parseBodyFragment(ArticleExtractor.extract(page))
        assertEquals(listOf("Town hall"), saved.select("h1, h2").eachText())
        assertEquals(listOf(paragraph), saved.select("p").eachText())
        assertEquals("Town hall $paragraph", saved.text())
    }

    @Test
    fun `cleans old reader copies while retaining inline article text`() {
        val saved = prepareArticleForReading(
            "<h1>Notes</h1><h2>Notes</h2><p>&nbsp;</p><p><em>Keep this</em></p>" +
                "<p>A<br> <br> <br>B</p><p>Listen to this article</p><p>4-minute listen</p>" +
                "<img src='data:image/png;base64,abc'><p color='white'>Last paragraph</p>",
            forNativeText = true,
        )
        val article = Jsoup.parseBodyFragment(saved)
        assertEquals(listOf("Notes"), article.select("h1, h2").eachText())
        assertEquals("Keep this", article.select("em").single().text())
        assertEquals(2, article.select("br").size)
        assertTrue(article.select("img, [color]").isEmpty())
        assertEquals("Notes Keep this A B Last paragraph", article.text())
    }

    @Test
    fun `finds article body and preserves paragraphs with inline text and list-only guides`() {
        val page = Jsoup.parse(
            "<main><article><p>Short card</p></article><div itemprop='articleBody'>" +
                "<ol><li><strong>" + "Instructions in the actual article. ".repeat(5) +
                "</strong></li></ol></div><p>Other site links.</p></main>",
        )
        val saved = Jsoup.parseBodyFragment(ArticleExtractor.extract(page))
        assertTrue(saved.text().contains("Instructions in the actual article."))
        assertFalse(saved.text().contains("Short card"))
        assertFalse(saved.text().contains("Other site links."))
    }

    @Test
    fun `rejects pages with no substantial article`() = runBlocking {
        val page = Jsoup.parse("<main><h1>Archive menu</h1><p>Select a topic.</p></main>", "https://example.com")
        assertFailsWith<WebsiteUnavailable> { ArticleExtractor.extract(page) }
        Unit
    }

    private companion object {
        const val PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jC6sAAAAASUVORK5CYII="
    }
}
