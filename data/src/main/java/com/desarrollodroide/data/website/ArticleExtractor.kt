package com.desarrollodroide.data.website

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist
import java.io.IOException
import java.util.Base64

internal object ArticleExtractor {
    private val articleSafelist = Safelist.relaxed()
        .addTags("figure", "figcaption", "article", "section", "time")
        .removeAttributes(":all", "class", "style", "id")
        .removeProtocols("a", "href", "ftp", "mailto")
        .removeProtocols("img", "src", "http")

    suspend fun extract(document: Document, image: suspend (HttpUrl) -> Pair<String, ByteArray>?): String {
        val page = document.clone()
        page.select("nav, aside, footer, form, script, style, noscript, iframe, [hidden], [aria-hidden=true]").remove()
        val content = page.select("article").maxByOrNull(::readableLength)?.takeIf { readableLength(it) >= 120 }
            ?: page.select("main, [role=main]").maxByOrNull(::readableLength)
            ?: page.body()
        if (readableLength(content) < 120) throw WebsiteUnavailable()

        val isolated = Document.createShell(page.baseUri())
        isolated.body().appendChild(content.clone())
        val cleaned = Cleaner(articleSafelist).clean(isolated).body()
        val pictures = cleaned.select("img")
        pictures.drop(3).forEach(Element::remove)
        pictures.take(3).forEach { picture ->
            val url = picture.attr("src").toHttpUrlOrNull()?.takeIf(::isWebsiteUrl)
            val downloaded = url?.let {
                try {
                    image(it)
                } catch (_: IOException) {
                    null
                } catch (_: WebsiteUnavailable) {
                    null
                }
            }
            if (downloaded == null) {
                picture.remove()
            } else {
                val (type, bytes) = downloaded
                picture.attr("src", "data:$type;base64,${Base64.getEncoder().encodeToString(bytes)}")
            }
        }
        val html = cleaned.html()
        if (html.toByteArray(Charsets.UTF_8).size > 768 * 1024) throw WebsiteUnavailable()
        return html
    }

    fun sanitizeRestoredHtml(html: String): String {
        val source = Jsoup.parseBodyFragment(html)
        val policy = Safelist(articleSafelist)
            .removeProtocols("img", "src", "https")
            .addProtocols("img", "src", "data")
        val cleaned = Cleaner(policy).clean(source).body()
        cleaned.select("img").forEach { picture ->
            val sourceUrl = picture.attr("src")
            val header = sourceUrl.substringBefore(',')
            val mime = header.removePrefix("data:").removeSuffix(";base64")
            val bytes = runCatching { Base64.getDecoder().decode(sourceUrl.substringAfter(',', "")) }.getOrNull()
            if (header != "data:$mime;base64" || bytes == null || bytes.size > 96 * 1024 ||
                rasterImageMime(bytes) != mime
            ) picture.remove()
        }
        return cleaned.html()
    }

    private fun readableLength(element: Element): Int =
        element.select("p, blockquote, pre").sumOf { it.text().length }
}

internal fun rasterImageMime(bytes: ByteArray): String? {
    val header = bytes.take(12).map { it.toInt() and 255 }
    return when {
        header.take(8) == listOf(137, 80, 78, 71, 13, 10, 26, 10) -> "image/png"
        header.take(3) == listOf(255, 216, 255) -> "image/jpeg"
        header.take(6) in listOf(listOf(71, 73, 70, 56, 55, 97), listOf(71, 73, 70, 56, 57, 97)) -> "image/gif"
        header.take(4) == listOf(82, 73, 70, 70) && header.drop(8) == listOf(87, 69, 66, 80) -> "image/webp"
        else -> null
    }
}
