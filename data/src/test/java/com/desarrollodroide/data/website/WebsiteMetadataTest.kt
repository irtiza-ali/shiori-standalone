package com.desarrollodroide.data.website

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class WebsiteMetadataTest {
    @Test
    fun `parses website text and resolves preview links against the page`() {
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
    fun `distinguishes temporary failures from unsupported responses and caps page size`() {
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
}
