package com.desarrollodroide.data.website

import com.desarrollodroide.data.backup.BookmarkFiles
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.safety.Cleaner
import org.jsoup.safety.Safelist
import java.util.Base64

internal object ArticleExtractor {
    private val articleSafelist = Safelist.relaxed()
        .addTags("figure", "figcaption", "article", "section", "time")
        .removeAttributes(":all", "class", "style", "id")
        .removeProtocols("a", "href", "ftp", "mailto")
        .removeProtocols("img", "src", "http")

    fun extract(document: Document): String = article(document).apply {
        select("img").remove()
        tidyArticleBlocks()
    }.checkedHtml()

    suspend fun extractOffline(document: Document, loadImage: suspend (HttpUrl) -> ByteArray?): String {
        val article = article(document)
        val images = article.select("img").map { it to it.attr("src") }
        images.forEach { (image, _) -> image.removeAttr("src") }
        var space = BookmarkFiles.MAX_ARTICLE - article.checkedHtml().toByteArray().size
        val seen = mutableSetOf<HttpUrl>()
        withTimeoutOrNull(12_000) {
            for ((image, source) in images) {
                if (seen.size >= 8 || space <= 0) break
                val url = source.toHttpUrlOrNull() ?: continue
                if (!seen.add(url)) continue
                val bytes = loadImage(url) ?: continue
                val mime = staticArticleImageMime(bytes) ?: continue
                if (bytes.size > MAX_STATIC_ARTICLE_IMAGE_BYTES) continue
                val embedded = "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)
                val addedBytes = embedded.length + " src=\"\"".length
                if (addedBytes > space) continue
                image.attr("src", embedded)
                space -= addedBytes
            }
        }
        article.select("img:not([src])").remove()
        article.tidyArticleBlocks()
        return article.checkedHtml()
    }

    private fun article(document: Document): Element {
        val page = document.clone()
        page.select(
            "nav, aside, footer, form, script, style, noscript, iframe, button, " +
                "[hidden], [aria-hidden=true], [role=navigation], [role=complementary], " +
                "[role=banner], [role=contentinfo], [role=dialog], [role=button], " +
                ".share-buttons, .social-share, .related-articles, .related-posts, " +
                ".newsletter-signup, .cookie-banner, .advertisement, .adsbygoogle, " +
                ".more-to-explore, .article-tease, .article-bottom-email-signup, " +
                ".article-share-container, .feedback-solicitation, .j-icon, .jstor-logo, .entry-tags",
        ).remove()
        val preferred = listOf(
            "[itemprop~=articleBody], .entry-content, .post-content, .article-body",
            "article, [role=article]",
            "main, [role=main]",
        ).firstNotNullOfOrNull { selector ->
            page.select(selector).maxByOrNull(::readableLength)?.takeIf { readableLength(it) >= MIN_TEXT }
        }
        val content = preferred ?: page.body()

        val isolated = Document.createShell(page.baseUri())
        isolated.body().appendChild(content.clone())
        val coverUrl = page.selectFirst("meta[property=og:image]")?.absUrl("content")
        val cover = coverUrl?.takeIf(String::isNotBlank)?.let { url ->
            page.select("img.wp-post-image, .featured-img-container img").firstOrNull {
                it.absUrl("src") == url && it !in content.select("img")
            }
        }
        if (cover != null && preferred != null) {
            val figure = isolated.body().prependElement("figure")
            figure.appendChild(cover.clone())
            cover.closest("figure, .featured-img-container")
                ?.selectFirst("figcaption, .caption")?.text()?.takeIf(String::isNotBlank)?.let {
                    figure.appendElement("figcaption").text(it)
                }
        }
        isolated.body().select("img").forEach { image ->
            val source = sequenceOf("data-src", "data-lazy-src", "data-original", "src")
                .map { image.absUrl(it) }
                .mapNotNull { it.toHttpUrlOrNull()?.takeIf(::isWebsiteUrl) }
                .firstOrNull()
            val isSmall = listOf("width", "height").any {
                image.attr(it).toIntOrNull()?.let { dimension -> dimension in 1..47 } == true
            }
            val isDecoration = image.classNames().any {
                it.lowercase() in decorativeImageClasses
            }
            if (source == null || isSmall || isDecoration ||
                source.encodedPath.lowercase().endsWith(".gif")
            ) image.remove() else image.attr("src", source.toString()).removeAttr("width").removeAttr("height")
        }
        val cleaned = Cleaner(articleSafelist).clean(isolated).body()
        cleaned.ownerDocument()?.outputSettings()?.prettyPrint(false)
        cleaned.tidyArticleBlocks()
        if (readableLength(cleaned) < MIN_TEXT) throw WebsiteUnavailable()
        return cleaned
    }

    private fun Element.checkedHtml(): String = html().also {
        if (it.toByteArray(Charsets.UTF_8).size > BookmarkFiles.MAX_ARTICLE) throw WebsiteUnavailable()
    }

    fun sanitizeRestoredHtml(html: String): String {
        val source = Jsoup.parseBodyFragment(html)
        val policy = Safelist(articleSafelist)
            .removeProtocols("img", "src", "https")
            .addProtocols("img", "src", "data")
        val cleaned = Cleaner(policy).clean(source).body()
        cleaned.retainStaticImages()
        return cleaned.html()
    }

    private fun readableLength(element: Element): Int {
        val blocks = "p, li, pre, blockquote, dd, td, div"
        return element.select(blocks).sumOf { block ->
            if (block.children().none { it.isBlock }) block.text().length
            else block.ownText().length
        }
    }

    private const val MIN_TEXT = 120
    private val decorativeImageClasses = setOf("logo", "icon", "emoji", "avatar", "tracking-pixel", "ad-image")
}

/** Cleans the display copy of saved, already sanitized article HTML. */
fun prepareArticleForReading(html: String, forNativeText: Boolean): String {
    val page = Jsoup.parseBodyFragment(html)
    page.outputSettings().prettyPrint(false)
    val article = page.body()
    article.select("video, audio, svg, iframe, source, object, embed").remove()
    article.retainStaticImages()
    article.tidyArticleBlocks()
    article.select("[color], [bgcolor], [style]").forEach {
        it.removeAttr("color").removeAttr("bgcolor").removeAttr("style")
    }
    if (forNativeText) {
        // HtmlCompat ignores table layout. Keep cells separated and each row on its own line.
        article.select("tr").forEach { row ->
            row.children().dropLast(1).forEach { it.appendText(" · ") }
            row.after("<br>")
        }
        article.select("figcaption, pre").forEach { it.tagName("p") }
        // Android's HTML parser ignores figure boundaries. Give images their own line.
        article.select("img").forEach { it.before("<br>").after("<br>") }
    }
    return article.html()
}

internal const val MAX_STATIC_ARTICLE_IMAGE_BYTES = 96 * 1024

private fun Element.retainStaticImages() {
    select("img").forEach { image ->
        if (decodeStaticArticleImage(image.attr("src")) == null) image.remove()
        else listOf("srcset", "sizes").forEach(image::removeAttr)
    }
}

fun decodeStaticArticleImage(source: String): ByteArray? {
    val header = source.substringBefore(',')
    if (header !in setOf("data:image/jpeg;base64", "data:image/png;base64", "data:image/webp;base64") ||
        source.length > header.length + 1 + MAX_STATIC_ARTICLE_IMAGE_BYTES * 4 / 3
    ) return null
    val bytes = try {
        Base64.getDecoder().decode(source.substringAfter(',', ""))
    } catch (_: IllegalArgumentException) {
        return null
    }
    return bytes.takeIf {
        it.isNotEmpty() && staticArticleImageMime(it) == header.substringAfter("data:").substringBefore(';')
    }
}

internal fun staticArticleImageMime(bytes: ByteArray): String? {
    return when (rasterImageMime(bytes)) {
        "image/jpeg" -> "image/jpeg"
        "image/png" -> {
            val chunks = java.nio.ByteBuffer.wrap(bytes)
            chunks.position(8)
            while (chunks.remaining() >= 12) {
                val length = chunks.int
                val type = chunks.int
                if (type == 0x6163544c || length < 0 || length > chunks.remaining() - 4) return null
                if (type == 0x49454e44) return "image/png"
                chunks.position(chunks.position() + length + 4)
            }
            null
        }
        "image/webp" -> {
            // VP8X marks animated WebP with bit 1 in the feature byte.
            if (bytes.size < 21 || (bytes[15] == 'X'.code.toByte() && bytes[20].toInt() and 2 != 0)) null
            else "image/webp"
        }
        else -> null
    }
}

private val listenPrompt = Regex("Listen to this (essay|article)", RegexOption.IGNORE_CASE)
private val listenDuration = Regex("[0-9]+[ -]min(?:ute)?s? listen", RegexOption.IGNORE_CASE)

private fun Element.tidyArticleBlocks() {
    select("p, h1, h2, h3, h4, h5, h6, figure").filter {
        it.text().replace("\u00a0", "").isBlank() && it.selectFirst("img, video, audio") == null
    }.forEach(Element::remove)

    val headings = "h1, h2, h3, h4, h5, h6"
    select(headings).forEach { heading ->
        var next = heading.nextElementSibling()
        while (next != null && next.`is`(headings) && heading.text().equals(next.text(), ignoreCase = true)) {
            val duplicate = next
            next = duplicate.nextElementSibling()
            duplicate.remove()
        }
    }

    // Older saved copies can contain the text of an audio player with the controls stripped.
    select("p").forEach { prompt ->
        val duration = prompt.nextElementSibling() ?: return@forEach
        if (listenPrompt.matches(prompt.text()) && duration.normalName() == "p" &&
            listenDuration.matches(duration.text())
        ) {
            duration.remove()
            prompt.remove()
        }
    }

    select("br").forEach { br ->
        val previous = br.previousSignificantSibling()
        if (previous is Element && previous.normalName() == "br") {
            val earlier = previous.previousSignificantSibling()
            if (earlier is Element && earlier.normalName() == "br") br.remove()
        }
    }
}

private fun Node.previousSignificantSibling(): Node? {
    var sibling = previousSibling()
    while (sibling is TextNode && sibling.isBlank) {
        sibling = sibling.previousSibling()
    }
    return sibling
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
