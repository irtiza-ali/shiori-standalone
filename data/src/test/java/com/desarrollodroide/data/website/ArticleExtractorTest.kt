package com.desarrollodroide.data.website

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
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
            <div class="featured-img-container"><img src="/cover.jpg" class="wp-post-image" width="9999999" height="800">
            <div class="caption">Archive cover</div></div>
            <article><div class="entry-content"><p>$paragraph</p>
            <figure><img data-src="/figure.png" src="/placeholder.png" width="1200" height="800" alt="Railway map"><figcaption>Map</figcaption></figure>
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
        assertEquals(listOf("/animated.png", "/cover.jpg", "/figure.png", "/missing.png"), requested.sorted())
        val restored = ArticleExtractor.sanitizeRestoredHtml(html)
        for (forNativeText in listOf(false, true)) {
            val saved = Jsoup.parseBodyFragment(prepareArticleForReading(restored, forNativeText))
            assertEquals(listOf("data:image/png;base64,$PNG", "data:image/png;base64,$PNG"), saved.select("img").eachAttr("src"))
            val images = saved.select("img")
            assertEquals("Railway map", images.last()?.attr("alt"))
            assertEquals("1200", images.last()?.attr("width"))
            assertEquals("800", images.last()?.attr("height"))
            assertFalse(images.first()!!.hasAttr("width"))
            assertFalse(images.first()!!.hasAttr("height"))
            assertTrue(saved.text().contains("Archive cover"))
            assertTrue(saved.text().contains(paragraph.trim()))
            assertFalse(saved.text().contains("Promotion"))
        }
    }

    @Test
    fun `slow first image does not prevent later images being saved in article order`() = runTest {
        val page = Jsoup.parse(
            "<article><p>${"Some article text. ".repeat(12)}</p>" +
                (1..5).joinToString("") { """<img src="/image$it.png" alt="image $it">""" } +
                "</article>",
            "https://example.com/story/",
        )
        var active = 0
        var peak = 0
        val png = Base64.getDecoder().decode(PNG)
        val html = ArticleExtractor.extractOffline(page) { url ->
            active++
            peak = maxOf(peak, active)
            try {
                delay(if (url.encodedPath == "/image1.png") 20_000 else 100)
                png
            } finally {
                active--
            }
        }
        assertEquals(3, peak)
        assertEquals(0, active)
        assertEquals(listOf("image 2", "image 3", "image 4", "image 5"),
            Jsoup.parseBodyFragment(html).select("img").eachAttr("alt"))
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
    fun `picks the Guardian article body and excludes repeated pull quotes`() {
        val body = "The research team catalogued the archive and described its findings in a new public report. ".repeat(5)
        val page = Jsoup.parse(
            """<article><header><p>Newsletter and headlines</p></header>
                <div data-gu-name="body"><p>$body</p>
                <div data-gu-name="pullquote">A duplicate quotation appears here.</div>
                <p>They published the report on Tuesday.</p></div></article>""",
            "https://www.theguardian.com/society/sample",
        )

        val html = ArticleExtractor.extract(page)
        assertTrue("They published the report on Tuesday." in html)
        assertFalse("Newsletter and headlines" in html)
        assertFalse("A duplicate quotation appears here." in html)
    }

    @Test
    fun `reader removes old audio player labels and empty nested blocks`() {
        val html = "<p>First paragraph.</p><div>Listen1.0x</div><div>Seek</div>" +
            "<div><div><br><br></div></div><p>Second paragraph.</p><p>Seek</p>"
        for (native in listOf(false, true)) {
            val result = prepareArticleForReading(html, forNativeText = native)
            assertFalse("Listen1.0x" in result)
            assertFalse("<div>" in result)
            assertEquals(
                listOf("First paragraph.", "Second paragraph.", "Seek"),
                Jsoup.parseBodyFragment(result).select("p").eachText(),
            )
        }
    }

    @Test
    fun `native markup retains code indentation and ordered list numbering`() {
        val html = "<pre>if ready:\n    run()</pre><p>A <code>second()</code> call.</p>" +
            "<blockquote>Quoted prose</blockquote><ol start='3'><li>First</li><li>Second</li></ol>"
        val native = Jsoup.parseBodyFragment(prepareArticleForReading(html, forNativeText = true))
        val blocks = native.select("shioricode")
        assertEquals(2, blocks.size)
        assertEquals("if\u00a0ready:\n\u00a0\u00a0\u00a0\u00a0run()", blocks.first()!!.wholeText())
        assertEquals("second()", blocks.last()!!.text())
        assertEquals("Quoted prose", native.selectFirst("blockquote")!!.text())
        assertTrue("3. First" in native.text())
        assertTrue("4. Second" in native.text())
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

    @Test
    fun `a teaser and link directory do not beat the full article`() {
        val page = Jsoup.parse(
            "<main><div class='entry-content'>${"Read our preview. ".repeat(10)}</div>" +
                "<ul>${(1..40).joinToString("") { "<li><a href='https://example.com/$it'>Browse directory entry $it</a></li>" }}</ul>" +
                "<article>Opening prose ${"and <strong>important detail</strong> ".repeat(18)}" +
                "<figure><figcaption>Photo caption</figcaption></figure>" +
                "<div class='comments'>${"Unrelated comment. ".repeat(100)}</div></article></main>",
        )
        val saved = Jsoup.parseBodyFragment(ArticleExtractor.extract(page))
        assertTrue("important detail" in saved.text())
        assertFalse("Read our preview" in saved.text())
        assertFalse("Browse directory" in saved.text())
        assertFalse("Unrelated comment" in saved.text())
    }

    @Test
    fun `preserves bare prose, math, attribution and article direction`() {
        val page = Jsoup.parse(
            "<footer>Site credits</footer><article lang='ar' dir='rtl'>${"Bare article prose. ".repeat(10)}" +
                "<p><span class='katex'><span class='katex-mathml'>Alternate formula</span>" +
                "<span class='katex-html' aria-hidden='true'>x<sup>2</sup></span></span></p>" +
                "<p>\u200b\u200c\ufeff</p><ol start='4'><li>Fourth</li></ol>" +
                "<blockquote>A quotation<footer>Its author</footer></blockquote>" +
                "<footer>Article sources</footer></article>",
        )
        val saved = Jsoup.parseBodyFragment(ArticleExtractor.extract(page))
        assertEquals("rtl", saved.selectFirst("article")?.attr("dir"))
        assertEquals("ar", saved.selectFirst("article")?.attr("lang"))
        assertEquals("4", saved.selectFirst("ol")?.attr("start"))
        assertEquals("2", saved.selectFirst("sup")?.text())
        assertTrue("Its author" in saved.text())
        assertTrue("Article sources" in saved.text())
        assertFalse("Site credits" in saved.text())
        assertFalse("Alternate formula" in saved.text())
        assertEquals(1, saved.select("p").size)
    }

    @Test
    fun `reads responsive images and recognizes lazy covers`() = runBlocking {
        val page = Jsoup.parse(
            "<meta name='og:image:secure_url' content='https://example.com/cover.png'>" +
                "<img class='wp-post-image' data-src='/cover.png'>" +
                "<article><p>${"Article body. ".repeat(16)}</p>" +
                "<picture><source srcset='/massive.png 2400w, /figure.png 1024w'>" +
                "<img src='/placeholder.png' width='1' height='1'></picture>" +
                "<img srcset='/mobile.webp 1x, /retina.webp 2x'></article>",
            "https://example.com/story",
        )
        val requested = mutableListOf<String>()
        val png = Base64.getDecoder().decode(PNG)
        val article = ArticleExtractor.extractOffline(page) {
            requested += it.encodedPath
            png
        }
        assertEquals(setOf("/cover.png", "/figure.png", "/retina.webp"), requested.toSet())
        assertEquals(3, Jsoup.parseBodyFragment(article).select("img").size)
    }

    @Test
    fun `static WebP checks the full chunk type and animation flag`() {
        fun webp(chunk: String, flags: Int) =
            ("RIFF" + "xxxx" + "WEBP" + chunk + "xxxx").encodeToByteArray() + flags.toByte()
        assertEquals("image/webp", staticArticleImageMime(webp("VP8X", 0)))
        assertEquals("image/webp", staticArticleImageMime(webp("VP8L", 0)))
        assertEquals(null, staticArticleImageMime(webp("VP8X", 2)))
        assertEquals(null, staticArticleImageMime(webp("BADX", 0)))
    }

    private companion object {
        const val PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jC6sAAAAASUVORK5CYII="
    }
}
