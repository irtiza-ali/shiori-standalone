package com.desarrollodroide.data.website

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class WebsiteMetadata(
    val title: String?,
    val description: String?,
    val images: List<HttpUrl>,
)

internal class WebsiteMetadataClient(private val client: OkHttpClient = sharedWebsiteClient) {
    suspend fun fetch(url: HttpUrl): WebsiteMetadata = metadata(document(url))

    fun metadata(document: Document): WebsiteMetadata {
        val title = document.selectFirst("meta[property=og:title]")?.attr("content").clean(512)
            ?: document.title().clean(512)
        val description = document.selectFirst("meta[name=description]")?.attr("content").clean(4096)
            ?: document.selectFirst("meta[property=og:description]")?.attr("content").clean(4096)
        val images = buildList {
            document.selectFirst("meta[property=og:image]")?.absUrl("content")?.let(::add)
            document.selectFirst("meta[name=twitter:image], meta[property=twitter:image]")?.absUrl("content")?.let(::add)
            document.selectFirst("link[rel~=icon]")?.absUrl("href")?.let(::add)
            document.location().toHttpUrlOrNull()?.resolve("/favicon.ico")?.toString()?.let(::add)
        }.mapNotNull { it.toHttpUrlOrNull()?.takeIf(::isWebsiteUrl) }.distinct()
        return WebsiteMetadata(title, description, images)
    }

    suspend fun document(url: HttpUrl): Document {
        return client.newCall(Request.Builder().url(url).header("Accept", "text/html, application/xhtml+xml").build())
            .readResponse { response ->
                checkResponse(response.code)
                if (response.code == 206 || response.header("Content-Range") != null) {
                    throw IOException("Website returned a partial page")
                }
                val body = response.body ?: throw WebsiteUnavailable()
                val type = body.contentType()
                if (type?.subtype !in listOf(null, "html", "xhtml+xml")) throw WebsiteUnavailable()
                val bytes = body.readAtMost(HTML_LIMIT)
                if (bytes.isEmpty()) throw WebsiteUnavailable()
                Jsoup.parse(bytes.inputStream(), type?.charset()?.name(), response.request.url.toString())
            }
    }

    suspend fun articlePage(url: HttpUrl): Document {
        val slug = url.pathSegments.filter(String::isNotBlank).singleOrNull()
        if (url.host == "daily.jstor.org" && url.port == 443 && slug != null && JSTOR_ARTICLE_SLUG.matches(slug)) {
            // The public WordPress post includes the article body and its published cover.
            // JSTOR Daily's page template also contains promos, recommendations and signup forms.
            val endpoint = url.resolve("/wp-json/wp/v2/posts")!!.newBuilder()
                .addQueryParameter("slug", slug)
                .addQueryParameter("_fields", "link,title,content,excerpt,_links,_embedded")
                .addQueryParameter("_embed", "wp:featuredmedia")
                .build()
            try {
                val response = readPublishedJson(endpoint)
                val post = response.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()
                    ?.takeIf { it.isJsonObject }?.asJsonObject ?: throw WebsiteUnavailable()
                val canonical = post.text("link")?.toHttpUrlOrNull()
                if (canonical != null && canonical.host == url.host &&
                    canonical.encodedPath.trimEnd('/') == url.encodedPath.trimEnd('/')
                ) {
                    return publishedDocument(post, url)
                }
            } catch (_: IOException) {
                // Fall back to the public webpage.
            } catch (_: WebsiteUnavailable) {
                // Fall back to the public webpage.
            }
        }
        return document(url)
    }

    suspend fun publishedArticle(document: Document): Document {
        val page = document.location().toHttpUrlOrNull() ?: throw WebsiteUnavailable()
        val endpoint = document.select("link[rel=alternate][type=application/json][href]")
            .asSequence()
            .mapNotNull { it.absUrl("href").toHttpUrlOrNull() }
            .firstOrNull {
                isWebsiteUrl(it) && it.host == page.host && it.port == page.port &&
                    WORDPRESS_POST_PATH.matches(it.encodedPath)
            } ?: throw WebsiteUnavailable()
        val post = readPublishedJson(endpoint.newBuilder().setQueryParameter("_fields", "content").build())
            .takeIf { it.isJsonObject }?.asJsonObject ?: throw WebsiteUnavailable()
        return publishedDocument(post, page)
    }

    private suspend fun readPublishedJson(endpoint: HttpUrl): JsonElement {
        val request = Request.Builder().url(endpoint).header("Accept", "application/json").build()
        return client.newCall(request).readResponse { response ->
            checkResponse(response.code)
            val finalUrl = response.request.url
            if (finalUrl.host != endpoint.host || finalUrl.port != endpoint.port ||
                response.code == 206 || response.header("Content-Range") != null
            ) throw WebsiteUnavailable()
            val body = response.body ?: throw WebsiteUnavailable()
            if (body.contentType()?.subtype != "json") throw WebsiteUnavailable()
            val bytes = body.readAtMost(HTML_LIMIT)
            runCatching { JsonParser.parseString(bytes.decodeToString()) }
                .getOrElse { throw WebsiteUnavailable() }
        }
    }

    private fun publishedDocument(post: JsonObject, url: HttpUrl): Document {
        val content = post.rendered("content")?.takeIf(String::isNotBlank) ?: throw WebsiteUnavailable()
        val page = Jsoup.parseBodyFragment("", url.toString())
        post.rendered("title")?.let { page.title(Jsoup.parse(it).text()) }
        post.rendered("excerpt")?.let {
            page.head().appendElement("meta").attr("name", "description").attr("content", Jsoup.parse(it).text())
        }
        val article = page.body().appendElement("article")
        val cover = runCatching {
            post.getAsJsonObject("_embedded").getAsJsonArray("wp:featuredmedia")
                .firstOrNull()?.asJsonObject
        }.getOrNull()
        cover?.text("source_url")?.toHttpUrlOrNull()?.takeIf(::isWebsiteUrl)?.let { image ->
            val figure = article.appendElement("figure")
            figure.appendElement("img").addClass("wp-post-image")
                .attr("src", image.toString()).attr("alt", cover.text("alt_text").orEmpty())
            cover.rendered("caption")?.let { Jsoup.parse(it).text() }?.takeIf(String::isNotBlank)?.let {
                figure.appendElement("figcaption").text(it)
            }
            page.head().appendElement("meta").attr("property", "og:image").attr("content", image.toString())
        }
        article.append(content)
        return page
    }

    private fun JsonObject.rendered(name: String): String? =
        get(name)?.takeIf { it.isJsonObject }?.asJsonObject?.text("rendered")

    private fun JsonObject.text(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    suspend fun image(url: HttpUrl, accept: String = "image/*"): ByteArray? {
        return client.newCall(Request.Builder().url(url).header("Accept", accept).build())
            .readResponse { response ->
                val body = response.body ?: return@readResponse null
                if (!response.isSuccessful || body.contentType()?.type != "image") return@readResponse null
                body.readAtMost(IMAGE_LIMIT)
            }
    }

    private fun checkResponse(code: Int) {
        if (code in 200..299) return
        if (code == 408 || code == 429 || code in 500..599) throw IOException("Website returned HTTP $code")
        throw WebsiteUnavailable()
    }

    private fun ResponseBody.readAtMost(limit: Long): ByteArray {
        if (contentLength() > limit || source().request(limit + 1)) throw WebsiteUnavailable()
        return source().readByteArray()
    }

    private fun String?.clean(limit: Int) = this?.trim()?.take(limit)?.ifBlank { null }
}

// Keep cancellation wired to the call until the body has been consumed. Receiving headers
// alone does not mean a download has finished.
private suspend fun <T> Call.readResponse(read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val value = try {
                    response.use(read)
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                    return
                }
                continuation.resume(value)
            }
        })
    }

internal class WebsiteUnavailable : Exception()

internal fun isWebsiteUrl(url: HttpUrl): Boolean =
    url.isHttps && url.username.isEmpty() && url.password.isEmpty()

/** Some older bookmarks store JSTOR Daily's address without HTTPS. Keep the saved link as-is. */
internal fun websiteDownloadUrl(link: String): HttpUrl? {
    val address = link.trim { it.isWhitespace() || it == '\u200b' || it == '\ufeff' }
    val url = address.toHttpUrlOrNull()
        ?: "https://$address".toHttpUrlOrNull()?.takeIf {
            it.host == "daily.jstor.org" && it.port == 443
        } ?: return null
    val httpsUrl = if (url.scheme == "http" && url.host == "daily.jstor.org" && url.port == 80) {
        url.newBuilder().scheme("https").port(443).build()
    } else {
        url
    }
    return httpsUrl.takeIf(::isWebsiteUrl)
}

private fun publicWebsiteClient() = OkHttpClient.Builder()
    .followSslRedirects(false)
    .dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            Dns.SYSTEM.lookup(hostname).filter(::isPublicAddress).ifEmpty {
                throw UnknownHostException("Website does not resolve to a public address")
            }
    })
    .addNetworkInterceptor { chain ->
        val address = chain.connection()?.route()?.socketAddress?.address
        if (!isWebsiteUrl(chain.request().url) || address == null || !isPublicAddress(address)) {
            throw IOException("Unsupported website address")
        }
        chain.proceed(chain.request())
    }
    .proxy(java.net.Proxy.NO_PROXY)
    .callTimeout(15, TimeUnit.SECONDS)
    .build()

private fun isPublicAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress) return false
    val first = address.address[0].toInt() and 0xff
    val second = address.address[1].toInt() and 0xff
    return if (address is Inet6Address) first and 0xe0 == 0x20
    else first != 0 && first < 224 && !(first == 100 && second in 64..127) &&
        !(first == 198 && second in 18..19)
}

private val sharedWebsiteClient by lazy { publicWebsiteClient() }

private const val HTML_LIMIT = 2L * 1024 * 1024
private const val IMAGE_LIMIT = 512L * 1024
private val WORDPRESS_POST_PATH = Regex("/wp-json/wp/v2/posts/[0-9]+/?")
private val JSTOR_ARTICLE_SLUG = Regex("[a-z0-9][a-z0-9-]*")
