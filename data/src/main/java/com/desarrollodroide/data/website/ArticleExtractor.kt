package com.desarrollodroide.data.website

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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

    fun extract(document: Document, image: (HttpUrl) -> Pair<String, ByteArray>?): String {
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

    private fun readableLength(element: Element): Int =
        element.select("p, blockquote, pre").sumOf { it.text().length }
}
