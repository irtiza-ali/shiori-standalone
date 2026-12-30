package com.desarrollodroide.data.website

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebsiteMetadataTest {
    @Test
    fun `Guardian requests keep the standard OkHttp user agent`() {
        val headers = { host: String ->
            Request.Builder().url("https://$host/article").header("Accept", "text/html").build()
                .withWebsiteUserAgent()
        }
        listOf("theguardian.com", "www.theguardian.com", "i.guim.co.uk").forEach { host ->
            assertNull(headers(host).header("User-Agent"))
            assertEquals("text/html", headers(host).header("Accept"))
        }
        assertEquals("Mozilla/5.0 (Android) ShioriStandalone/1.0", headers("example.com").header("User-Agent"))
        assertEquals("Mozilla/5.0 (Android) ShioriStandalone/1.0", headers("www.theguardian.com.example.com").header("User-Agent"))
    }

    @Test
    fun `website downloads reject special-use networks`() {
        val specialUse = listOf(
            "192.0.0.7", "192.0.2.1", "198.51.100.1", "203.0.113.1",
            "100.72.0.1", "198.19.0.1", "2001::1", "2002::1", "2001:db8::1", "3fff::1",
        )
        specialUse.forEach { assertFalse(isPublicAddress(InetAddress.getByName(it)), it) }
        listOf("8.8.8.8", "2606:4700::1111").forEach {
            assertTrue(isPublicAddress(InetAddress.getByName(it)), it)
        }
    }

    @Test
    fun `social metadata accepts alternate markup and prefers usable large icons`() {
        val page = org.jsoup.Jsoup.parse(
            """
            <title>Fallback</title>
            <meta name="OG:TITLE" content="   A
                useful   title ">
            <meta property="TWITTER:DESCRIPTION" content="Description   with spacing">
            <meta property="og:image" content="http://example.com/insecure.png">
            <meta name="OG:IMAGE:SECURE_URL" content="/cover.png">
            <link rel="icon" type="image/svg+xml" href="/icon.svg">
            <link rel="shortcut icon" sizes="16x16" href="/tiny.ico">
            <link rel="ICON" sizes="32x32" href="/small.png">
            <link rel="APPLE-TOUCH-ICON" sizes="180x180" href="/touch.png">
            """.trimIndent(),
            "https://example.com/story",
        )
        val metadata = WebsiteMetadataClient().metadata(page)
        assertEquals("A useful title", metadata.title)
        assertEquals("Description with spacing", metadata.description)
        assertEquals(listOf("/cover.png", "/touch.png", "/small.png", "/tiny.ico", "/favicon.ico"),
            metadata.images.map { it.encodedPath })
    }

    @Test
    fun `published article accepts JSON alternate links with a charset`() = runBlocking {
        val page = org.jsoup.Jsoup.parse(
            """<link rel="alternate" type="Application/JSON; charset=utf-8" href="/wp-json/wp/v2/posts/42">""",
            "https://example.com/story",
        )
        val client = WebsiteMetadataClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/wp-json/wp/v2/posts/42", request.url.encodedPath)
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("""{"content":{"rendered":"<p>Published text.</p>"}}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build())
        assertEquals("Published text.", client.publishedArticle(page).body().text())
    }

    @Test
    fun `unsupported website addresses produce a terminal error`() = runBlocking {
        val client = WebsiteMetadataClient()
        for (address in listOf("http://example.com/", "https://reader:password@example.com/")) {
            assertFailsWith<UnsupportedWebsiteAddress> { client.document(address.toHttpUrl()) }
        }
    }

    @Test
    fun `website failures distinguish blocked pages, unavailable connections, TLS and unreadable content`() = runBlocking {
        MockWebServer().use { server ->
            val client = WebsiteMetadataClient(OkHttpClient())
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setResponseCode(429))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf").setBody("PDF"))

            val denied = assertFailsWith<WebsiteUnavailable> { client.fetch(server.url("/article")) }
            assertEquals(WebsiteFailure(WebsiteFailureReason.HTTP, 403), websiteFailure(denied))
            val limited = assertFailsWith<TemporaryWebsiteResponse> { client.fetch(server.url("/article")) }
            assertEquals(WebsiteFailure(WebsiteFailureReason.HTTP, 429), websiteFailure(limited))
            val unreadable = assertFailsWith<WebsiteUnavailable> { client.fetch(server.url("/article")) }
            assertEquals(WebsiteFailure(WebsiteFailureReason.CONTENT), websiteFailure(unreadable))
            assertEquals(WebsiteFailure(WebsiteFailureReason.CONNECTION), websiteFailure(IOException()))
            assertEquals(
                WebsiteFailure(WebsiteFailureReason.TLS),
                websiteFailure(javax.net.ssl.SSLHandshakeException("Untrusted certificate")),
            )
        }
    }

    @Test
    fun `article image bounds reject excessive edges and total pixels`() {
        assertTrue(isSupportedArticleImageSize(6000, 6000))
        assertFalse(isSupportedArticleImageSize(7000, 6000))
        assertFalse(isSupportedArticleImageSize(Int.MAX_VALUE, 96))
        assertFalse(isSupportedArticleImageSize(-1, 1200))
    }

    @Test
    fun `JSTOR Daily bookmark URLs resolve to the public HTTPS address`() {
        val path = "the-rise-and-fall-of-the-public-sandbox/"
        val expected = "https://daily.jstor.org/$path"
        listOf(expected, "http://daily.jstor.org/$path", "daily.jstor.org/$path", "\uFEFF$expected\u200B")
            .forEach { assertEquals(expected, websiteDownloadUrl(it)?.toString()) }
        assertNull(websiteDownloadUrl("http://daily.jstor.org:8080/$path"))
        assertNull(websiteDownloadUrl("http://daily.jstor.org.example.net/$path"))
        assertNull(websiteDownloadUrl("http://reader:password@daily.jstor.org/$path"))
        assertNull(websiteDownloadUrl("http://192.168.1.1/$path"))
        assertNull(websiteDownloadUrl("ftp://daily.jstor.org/$path"))
    }

    @Test
    fun `JSTOR Daily downloads the public post and resolves its featured image`() = runBlocking {
        val body = "The city archives document how public spaces have changed over several generations. ".repeat(4)
        val url = "https://daily.jstor.org/public-sandbox/".toHttpUrl()
        val client = WebsiteMetadataClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/wp-json/wp/v2/posts", request.url.encodedPath)
            assertEquals("public-sandbox", request.url.queryParameter("slug"))
            assertEquals("application/json", request.header("Accept"))
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(
                    """[{"link":"$url","title":{"rendered":"Public sandbox"},"content":{"rendered":"<p>$body</p>"},
                        "_embedded":{"wp:featuredmedia":[{"source_url":"https://daily.jstor.org/cover.jpg",
                        "caption":{"rendered":"<p>Archive photo</p>"}}]}}]"""
                        .toResponseBody("application/json".toMediaType()),
                ).build()
        }.build())
        val document = client.articlePage(url)
        assertEquals("Public sandbox", client.metadata(document).title)
        assertEquals("https://daily.jstor.org/cover.jpg", document.selectFirst("figure img")?.absUrl("src"))
        assertTrue(ArticleExtractor.extract(document).contains(body.trim()))
    }

    @Test
    fun `parses website text and resolves preview links against the page`() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("""
                <head><base href="https://example.com/articles/">
                <title>Fallback</title><meta property="og:title" content="A &amp; B">
                <meta name="description" content="A short overview">
                <meta property="og:image" content="photo.png">
                <link rel="shortcut icon" href="../icon.png"></head>
            """.trimIndent()))
            val result = WebsiteMetadataClient(OkHttpClient()).fetch(server.url("/page"))
            assertEquals("A & B", result.title)
            assertEquals("A short overview", result.description)
            assertEquals(
                listOf("https://example.com/articles/photo.png", "https://example.com/icon.png"),
                result.images.map { it.toString() },
            )
            assertEquals("text/html, application/xhtml+xml", server.takeRequest().getHeader("Accept"))
        }
    }

    @Test
    fun `distinguishes temporary failures from unsupported responses and caps page size`() = runBlocking {
        MockWebServer().use { server ->
            val client = WebsiteMetadataClient(OkHttpClient())
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf").setBody("PDF"))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setChunkedBody(
                "x".repeat(2 * 1024 * 1024 + 1), 4096,
            ))
            assertFailsWith<IOException> { client.fetch(server.url("/temporarily-unavailable")) }
            assertFailsWith<WebsiteUnavailable> { client.fetch(server.url("/pdf")) }
            assertFailsWith<WebsiteUnavailable> { client.fetch(server.url("/large")) }
        }
        assertFalse(isWebsiteUrl("http://example.com".toHttpUrl()))
        assertFalse(isWebsiteUrl("https://user:password@example.com".toHttpUrl()))
    }

    @Test
    fun `extracts a readable article from a document above one MiB`() = runBlocking {
        MockWebServer().use { server ->
            val article = "The article is readable even when its host sends a large page. ".repeat(5)
            val html = "<!--" + "x".repeat(1250 * 1024) + "--><article><p>$article</p></article>"
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(html))
            val client = WebsiteMetadataClient(OkHttpClient())
            val saved = ArticleExtractor.extract(client.document(server.url("/article")))
            assertTrue(saved.contains(article.trim()))
        }
    }

    @Test
    fun `a disconnected article body fails and a fresh request can succeed`() = runBlocking {
        MockWebServer().use { server ->
            val client = WebsiteMetadataClient(OkHttpClient())
            val article = "<article><p>${"The restored page contains enough article text. ".repeat(20)}</p></article>"
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(article)
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(article))
            assertFailsWith<IOException> { client.document(server.url("/article")) }
            val html = ArticleExtractor.extract(client.document(server.url("/article")))
            assertTrue(html.contains("The restored page"))
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `rejects partial HTML and shares one response between metadata and article extraction`() = runBlocking {
        MockWebServer().use { server ->
            val client = WebsiteMetadataClient(OkHttpClient())
            val paragraph = "An article can share its original HTML response with bookmark details. ".repeat(3)
            val html = "<title>Shared title</title><article><p>$paragraph</p></article>"
            server.enqueue(MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 0-299/500")
                .setHeader("Content-Type", "text/html").setBody(html))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(html))
            val url = server.url("/story")
            assertFailsWith<IOException> { client.document(url) }
            val document = client.document(url)
            assertEquals("Shared title", client.metadata(document).title)
            assertTrue(ArticleExtractor.extract(document).contains("original HTML response"))
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun `cancelling while reading the body cancels the HTTP call`() = runBlocking {
        MockWebServer().use { server ->
            val headers = CountDownLatch(1)
            val cancelled = CountDownLatch(1)
            val client = WebsiteMetadataClient(OkHttpClient.Builder().eventListener(object : EventListener() {
                override fun responseHeadersEnd(call: Call, response: okhttp3.Response) {
                    headers.countDown()
                }

                override fun canceled(call: Call) {
                    cancelled.countDown()
                }
            }).build())
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("x".repeat(8192))
                .throttleBody(1024, 1, TimeUnit.SECONDS))
            val request = launch(Dispatchers.IO) { client.document(server.url("/slow")) }
            assertTrue(headers.await(5, TimeUnit.SECONDS))
            request.cancelAndJoin()
            assertTrue(cancelled.await(5, TimeUnit.SECONDS))
        }
    }
}
