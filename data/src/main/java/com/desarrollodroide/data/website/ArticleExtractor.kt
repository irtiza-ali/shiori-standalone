package com.desarrollodroide.data.website

import com.desarrollodroide.data.backup.BookmarkFiles
import kotlinx.coroutines.launch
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
import org.jsoup.select.NodeVisitor
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

internal object ArticleExtractor {
    private val articleSafelist = Safelist.relaxed()
        .addTags("figure", "figcaption", "article", "section", "time")
        .removeAttributes(":all", "class", "style", "id")
        .addAttributes(":all", "dir", "lang")
        .addAttributes("ol", "start")
        .removeProtocols("a", "href", "ftp", "mailto")
        .removeProtocols("img", "src", "http")

    fun extract(document: Document): String = article(document).apply {
        select("img").remove()
        tidyArticleBlocks()
    }.checkedHtml()

    suspend fun extractOffline(document: Document, loadImage: suspend (HttpUrl) -> ByteArray?): String =
        extractOfflineWithWordCount(document, loadImage).html

    data class OfflineExtraction(val html: String, val wordCount: Int)

    suspend fun extractOfflineWithWordCount(
        document: Document,
        loadImage: suspend (HttpUrl) -> ByteArray?,
    ): OfflineExtraction {
        val article = article(document)
        val images = article.select("img").mapNotNull { image ->
            val url = image.attr("src").toHttpUrlOrNull()
            image.removeAttr("src")
            url?.let { image to it }
        }.distinctBy { it.second }.take(8)
        if (images.isNotEmpty()) {
            var space = BookmarkFiles.MAX_ARTICLE - article.checkedHtml().toByteArray().size
            if (space > 0) {
                val embeddedImages = arrayOfNulls<String>(images.size)
                val nextImage = AtomicInteger()
                withTimeoutOrNull(12_000) {
                    // Three workers overlap slow hosts. Apply completed results in document order.
                    repeat(minOf(3, images.size)) {
                        launch {
                            while (true) {
                                val index = nextImage.getAndIncrement()
                                if (index >= images.size) break
                                val bytes = loadImage(images[index].second) ?: continue
                                if (bytes.size > MAX_STATIC_ARTICLE_IMAGE_BYTES) continue
                                val mime = staticArticleImageMime(bytes) ?: continue
                                embeddedImages[index] = "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)
                            }
                        }
                    }
                }
                images.forEachIndexed { index, (image, _) ->
                    val embedded = embeddedImages[index] ?: return@forEachIndexed
                    val addedBytes = embedded.length + " src=\"\"".length
                    if (addedBytes <= space) {
                        image.attr("src", embedded)
                        space -= addedBytes
                    }
                }
            }
        }
        article.select("img:not([src])").remove()
        article.tidyArticleBlocks()
        return OfflineExtraction(article.checkedHtml(), articleWordCount(article))
    }

    private fun article(document: Document): Element {
        val page = document.clone()
        page.select("footer").forEach { footer ->
            if (footer.closest("article, [role=article], blockquote") != null) {
                footer.tagName("div").removeAttr("role")
            } else footer.remove()
        }
        page.select(".katex > .katex-mathml + .katex-html").forEach {
            it.previousElementSibling()?.remove()
        }
        page.select("[aria-hidden=true]").forEach {
            if (it.closest(".katex-html, .MathJax, mjx-container") == null) it.remove()
        }
        page.select(
            "nav, aside, form, script, style, noscript, iframe, button, " +
                "[hidden], [role=navigation], [role=complementary], " +
                "[role=banner], [role=contentinfo], [role=dialog], [role=button], " +
                ".share-buttons, .social-share, .related-articles, .related-posts, " +
                ".newsletter-signup, .cookie-banner, .advertisement, .adsbygoogle, " +
                ".more-to-explore, .article-tease, .article-bottom-email-signup, " +
                ".article-share-container, .feedback-solicitation, .j-icon, .jstor-logo, .entry-tags, " +
                ".comments, #comments, .comment-list, .comments-area, #disqus_thread, .link-directory, " +
                "[data-gu-name=pullquote]",
        ).remove()
        page.select("ul, ol").forEach { list ->
            if (list.parent()?.closest("ul, ol") != null ||
                list.closest("$bodySelector, $articleSelector") != null
            ) return@forEach
            val links = list.select("a[href]")
            val textLength = list.text().length
            if (links.size >= 8 && links.sumOf { it.text().length } > textLength * 0.85) list.remove()
        }
        val content = selectContent(page.body()) ?: throw WebsiteUnavailable()

        val isolated = Document.createShell(page.baseUri())
        isolated.body().appendChild(content.clone())
        val coverUrls = page.socialImageUrls().toSet()
        val contentImages = content.select("img").toSet()
        val cover = if (coverUrls.isEmpty()) null else {
            page.select("img.wp-post-image, .featured-img-container img").firstOrNull { image ->
                image !in contentImages && imageSources(image).any { it in coverUrls }
            }
        }
        if (cover != null && content != page.body()) {
            val figure = isolated.body().prependElement("figure")
            figure.appendChild(cover.clone())
            cover.closest("figure, .featured-img-container")
                ?.selectFirst("figcaption, .caption")?.text()?.takeIf(String::isNotBlank)?.let {
                    figure.appendElement("figcaption").text(it)
                }
        }
        isolated.body().select("img").forEach { image ->
            val dimensionsAreTiny = listOf("width", "height").any {
                image.attr(it).toIntOrNull()?.let { dimension -> dimension in 1..47 } == true
            }
            val isDecoration = image.classNames().any { it.lowercase() in decorativeImageClasses }
            val responsive = responsiveSources(image)
            val source = if (dimensionsAreTiny) responsive.firstOrNull() else imageSources(image, responsive).firstOrNull()
            if (source == null || isDecoration) {
                image.remove()
            } else {
                if (dimensionsAreTiny) image.removeAttr("width").removeAttr("height")
                image.attr("src", source.toString()).sanitizeImageDimensions()
            }
        }
        val cleaned = Cleaner(articleSafelist).clean(isolated).body()
        cleaned.ownerDocument()?.outputSettings()?.prettyPrint(false)
        cleaned.tidyArticleBlocks()
        if (selectContent(cleaned) == null) throw WebsiteUnavailable()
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
        cleaned.ownerDocument()?.outputSettings()?.prettyPrint(false)
        cleaned.retainStaticImages()
        return cleaned.html()
    }

    private val bodySelector = "[itemprop~=articleBody], .entry-content, .post-content, .article-body, article [data-gu-name=body]"
    private val articleSelector = "article, [role=article]"
    private val mainSelector = "main, [role=main]"

    private fun selectContent(root: Element): Element? {
        val candidates = (root.select("$bodySelector, $articleSelector, $mainSelector") + root).toSet()
        val offsets = mutableMapOf<Element, Pair<Int, Int>>()
        var prose = 0
        var linked = 0
        var linkDepth = 0
        var best: Element? = null
        var bestScore = 0.0
        // Count each text node once, including inline markup and bare article text.
        root.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node is Element) {
                    if (node.normalName() == "a") linkDepth++
                    if (node in candidates) offsets[node] = prose to linked
                } else if (node is TextNode) {
                    val length = node.text().trim().length
                    if (linkDepth > 0) linked += length else prose += length
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (node !is Element) return
                if (node.normalName() == "a") linkDepth--
                val (startingProse, startingLinks) = offsets.remove(node) ?: return
                val textLength = prose - startingProse
                if (textLength < MIN_TEXT) return
                val linkLength = linked - startingLinks
                if (linkLength > textLength * 2) return
                // A surrounding main or body often repeats most of this candidate's score,
                // plus a teaser or byline from a sibling. Give the narrower container room to win.
                val preference = when {
                    node.`is`(bodySelector) -> 1.80
                    node.`is`(articleSelector) -> 1.65
                    node.`is`(mainSelector) -> 1.05
                    else -> 1.0
                }
                val score = preference * textLength * (textLength.toDouble() / (textLength + linkLength))
                if (score > bestScore) {
                    best = node
                    bestScore = score
                }
            }
        })
        return best
    }

    private fun imageSources(image: Element, responsive: List<HttpUrl> = responsiveSources(image)): Sequence<HttpUrl> =
        sequenceOf("data-src", "data-lazy-src", "data-original").mapNotNull { image.staticImageUrl(image.attr(it)) } +
            responsive.asSequence() + listOfNotNull(image.staticImageUrl(image.attr("src"))).asSequence()

    private fun responsiveSources(image: Element): List<HttpUrl> {
        val sources = image.parent()?.takeIf { it.normalName() == "picture" }
            ?.children()?.filter { it.normalName() == "source" }.orEmpty()
        return (listOf(image) + sources).flatMap { element ->
            listOf("data-srcset", "srcset").flatMap { attribute ->
                parseSrcset(element, element.attr(attribute))
            }
        }.sortedWith(compareBy<Pair<HttpUrl, Int>> { (it.second > 1200) }
            .thenBy { if (it.second > 1200) it.second else -it.second })
            .map { it.first }.distinct()
    }

    private fun parseSrcset(element: Element, value: String): List<Pair<HttpUrl, Int>> = buildList {
        var index = 0
        while (index < value.length) {
            while (index < value.length && (value[index].isWhitespace() || value[index] == ',')) index++
            val urlStart = index
            while (index < value.length && !value[index].isWhitespace()) index++
            val urlToken = value.substring(urlStart, index)
            var size = 1
            if (!urlToken.endsWith(',')) {
                val descriptorStart = index
                while (index < value.length && value[index] != ',') index++
                val descriptor = value.substring(descriptorStart, index).trim()
                size = when {
                    descriptor.endsWith("w") -> descriptor.dropLast(1).toIntOrNull() ?: 0
                    descriptor.endsWith("x") -> descriptor.dropLast(1).toFloatOrNull()
                        ?.takeIf { it.isFinite() && it > 0f }?.let { (it * 600).toInt() } ?: 0
                    descriptor.isEmpty() -> 1
                    else -> 0
                }
            }
            if (size > 0) element.staticImageUrl(urlToken.trimEnd(','))?.let { add(it to size) }
        }
    }

    private fun Element.staticImageUrl(value: String): HttpUrl? =
        if (value.isBlank()) null else (value.toHttpUrlOrNull() ?: baseUri().toHttpUrlOrNull()?.resolve(value))
            ?.takeIf {
                val extension = it.encodedPath.substringAfterLast('.', "").lowercase()
                isWebsiteUrl(it) && extension !in setOf("gif", "svg", "svgz", "avif")
            }

    private const val MIN_TEXT = 120
    private val decorativeImageClasses = setOf("logo", "icon", "emoji", "avatar", "tracking-pixel", "ad-image")
}

/** Cleans the display copy of saved, already sanitized article HTML. */
fun prepareArticleForReading(html: String, forNativeText: Boolean, showImages: Boolean = true): String {
    val page = Jsoup.parseBodyFragment(html)
    page.outputSettings().prettyPrint(false)
    val article = page.body()
    article.select("video, audio, svg, iframe, source, object, embed, [data-testid=audio-player]").remove()
    when {
        !showImages -> article.select("img").remove()
        forNativeText -> article.select("img").forEach { image ->
            if (hasStaticArticleImageHeader(image.attr("src"))) image.sanitizeImageDimensions()
            else image.remove()
        }
        else -> article.retainStaticImages()
    }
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
        article.select("figcaption").forEach { it.tagName("p") }
        article.select("pre").forEach { pre ->
            val lines = pre.wholeText().replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n').split('\n')
            val code = pre.tagName("div").empty().appendElement("shioricode")
            lines.forEachIndexed { index, line ->
                if (index > 0) code.appendElement("br")
                code.appendChild(TextNode(line.replace("\t", "    ").replace(' ', '\u00a0')))
            }
        }
        article.select("code").forEach { it.tagName("shioricode") }
        article.select("ol").forEach { list ->
            var number = list.attr("start").toIntOrNull() ?: 1
            list.children().filter { it.normalName() == "li" }.forEach { item ->
                number = item.attr("value").toIntOrNull() ?: number
                item.tagName("div").prependText("$number. ")
                if (number < Int.MAX_VALUE) number++
            }
            list.tagName("div")
        }
        // HtmlCompat recognizes div as a block. Keep figures together without adding blank lines.
        article.select("figure").forEach { it.tagName("div") }
    }
    return article.html()
}

internal const val MAX_STATIC_ARTICLE_IMAGE_BYTES = 96 * 1024

private fun Element.retainStaticImages() {
    select("img").forEach { image ->
        if (decodeStaticArticleImage(image.attr("src")) == null) image.remove()
        else image.removeAttr("srcset").removeAttr("sizes").sanitizeImageDimensions()
    }
}

private fun Element.sanitizeImageDimensions() {
    val width = attr("width").toIntOrNull()
    val height = attr("height").toIntOrNull()
    if (width != null && height != null && isSupportedArticleImageSize(width, height)) {
        attr("width", width.toString())
        attr("height", height.toString())
    } else {
        removeAttr("width").removeAttr("height")
    }
}

private val staticArticleImageHeaders = setOf("data:image/jpeg;base64", "data:image/png;base64", "data:image/webp;base64")

private fun hasStaticArticleImageHeader(source: String): Boolean {
    val comma = source.indexOf(',')
    if (comma !in 0..32) return false
    val payloadLength = source.length - comma - 1
    return source.substring(0, comma) in staticArticleImageHeaders &&
        payloadLength in 16..((MAX_STATIC_ARTICLE_IMAGE_BYTES + 2) / 3) * 4
}

fun decodeStaticArticleImage(source: String): ByteArray? {
    if (!hasStaticArticleImageHeader(source)) return null
    val header = source.substringBefore(',')
    val bytes = try {
        Base64.getDecoder().decode(source.substringAfter(',', ""))
    } catch (_: IllegalArgumentException) {
        return null
    }
    return bytes.takeIf {
        it.size in 1..MAX_STATIC_ARTICLE_IMAGE_BYTES && staticArticleImageMime(it) == header.substringAfter("data:").substringBefore(';')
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
            if (bytes.size < 20) return null
            when (String(bytes, 12, 4, Charsets.US_ASCII)) {
                "VP8X" -> "image/webp".takeIf { bytes.size >= 21 && bytes[20].toInt() and 2 == 0 }
                "VP8 ", "VP8L" -> "image/webp"
                else -> null
            }
        }
        else -> null
    }
}

private val listenPrompt = Regex("Listen to this (essay|article)", RegexOption.IGNORE_CASE)
private val playerSpeed = Regex("Listen\\s*\\d(?:[.,]\\d+)?[x×]", RegexOption.IGNORE_CASE)
private val listenDuration = Regex("[0-9]+[ -]min(?:ute)?s? listen", RegexOption.IGNORE_CASE)

private fun Element.tidyArticleBlocks() {
    select("p, div, h1, h2, h3, h4, h5, h6, figure, figcaption, blockquote").filter {
        it.text().all { character -> character.isWhitespace() || character in "\u200b\u200c\u200d\ufeff" } && it.selectFirst("img, video, audio, hr") == null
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

    select("p, div, span").filter { playerSpeed.matches(it.text()) }
        .forEach { label ->
            val controls = label.nextElementSibling() ?: return@forEach
            if (controls.text().equals("Seek", ignoreCase = true)) {
                controls.remove()
                label.remove()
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
