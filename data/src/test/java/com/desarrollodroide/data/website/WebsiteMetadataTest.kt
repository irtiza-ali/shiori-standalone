package com.desarrollodroide.data.website

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebsiteMetadataTest {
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
                "x".repeat(1024 * 1024 + 1), 4096,
            ))
            assertFailsWith<IOException> { client.fetch(server.url("/temporarily-unavailable")) }
            assertFailsWith<WebsiteUnavailable> { client.fetch(server.url("/pdf")) }
            assertFailsWith<WebsiteUnavailable> { client.fetch(server.url("/large")) }
        }
        assertFalse(isWebsiteUrl("http://example.com".toHttpUrl()))
        assertFalse(isWebsiteUrl("https://user:password@example.com".toHttpUrl()))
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
            val html = ArticleExtractor.extract(client.document(server.url("/article"))) { null }
            assertTrue(html.contains("The restored page"))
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
