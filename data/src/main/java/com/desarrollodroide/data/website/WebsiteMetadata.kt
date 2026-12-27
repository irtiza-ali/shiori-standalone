package com.desarrollodroide.data.website

import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

internal data class WebsiteMetadata(
    val title: String?,
    val description: String?,
    val images: List<HttpUrl>,
)

internal class WebsiteMetadataClient(private val client: OkHttpClient = publicWebsiteClient()) {
    fun fetch(url: HttpUrl): WebsiteMetadata {
        val document = document(url)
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

    fun document(url: HttpUrl): Document {
        return client.newCall(Request.Builder().url(url).header("Accept", "text/html, application/xhtml+xml").build())
            .execute().use { response ->
                checkResponse(response.code)
                val body = response.body ?: throw WebsiteUnavailable()
                val type = body.contentType()
                if (type?.subtype !in listOf(null, "html", "xhtml+xml")) throw WebsiteUnavailable()
                val bytes = body.readAtMost(HTML_LIMIT)
                Jsoup.parse(bytes.inputStream(), type?.charset()?.name(), response.request.url.toString())
            }
    }

    fun articleImage(url: HttpUrl): Pair<String, ByteArray>? =
        client.newCall(Request.Builder().url(url).header("Accept", "image/*").build())
            .execute().use { response ->
                val body = response.body ?: return null
                val type = body.contentType()?.let { "${it.type}/${it.subtype}" }
                if (!response.isSuccessful || type !in articleImageTypes) return null
                requireNotNull(type) to body.readAtMost(96L * 1024)
            }

    fun image(url: HttpUrl): ByteArray? {
        return client.newCall(Request.Builder().url(url).header("Accept", "image/*").build())
            .execute().use { response ->
                val body = response.body ?: return null
                if (!response.isSuccessful || body.contentType()?.type != "image") return null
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

internal class WebsiteUnavailable : Exception()

internal fun isWebsiteUrl(url: HttpUrl): Boolean =
    url.isHttps && url.username.isEmpty() && url.password.isEmpty()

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

private val articleImageTypes = setOf("image/png", "image/jpeg", "image/gif", "image/webp")

private const val HTML_LIMIT = 1024L * 1024
private const val IMAGE_LIMIT = 512L * 1024
