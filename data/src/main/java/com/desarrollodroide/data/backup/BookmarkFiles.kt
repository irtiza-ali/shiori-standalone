package com.desarrollodroide.data.backup

import com.desarrollodroide.model.SERVER_TIMESTAMP
import com.google.gson.JsonElement
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.model.serverTimestampNow
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.DocumentType
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.select.NodeVisitor
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.util.Locale
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.CRC32
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class BookmarkFileFormat(val mimeType: String, val extension: String) {
    HTML("text/html", "html"),
    JSON("application/json", "json"),
    ZIP("application/zip", "zip"),
}

internal data class PortableBookmark(
    val url: String,
    val title: String = "",
    val excerpt: String = "",
    val author: String = "",
    val created: String = "",
    val modified: String = "",
    val tags: List<String> = emptyList(),
    val article: String? = null,
    val image: ByteArray? = null,
    val annotations: List<BookmarkAnnotation> = emptyList(),
)

internal data class PortableLibrary(
    val bookmarks: List<PortableBookmark>,
    val tags: List<String> = emptyList(),
    val settings: JsonObject? = null,
    val skipped: Int = 0,
)

internal object BookmarkFiles {
    private const val VERSION = 1
    private const val FORMAT = "shiori-standalone"
    private const val MAX_DOCUMENT = 12 * 1024 * 1024
    private const val MAX_ARCHIVE = 48 * 1024 * 1024
    internal const val MAX_ARTICLE = 768 * 1024
    internal const val MAX_IMAGE = 512 * 1024
    private const val MAX_BOOKMARKS = 20_000
    private const val MAX_HTML_MARKUP = 250_000
    private const val MAX_HTML_DEPTH = 128
    private val payloadName = Regex("(articles|images)/[1-9][0-9]*\\.(html|img)")

    fun read(
        input: InputStream,
        tempDirectory: File? = null,
        checkActive: () -> Unit = {},
    ): Pair<BookmarkFileFormat, PortableLibrary> =
        input.buffered().use { source ->
            source.mark(4)
            val signature = ByteArray(4)
            var count = 0
            while (count < signature.size) {
                val read = source.read(signature, count, signature.size - count)
                if (read < 0) break
                count += read
            }
            source.reset()
            if (count == 4 && signature.contentEquals(byteArrayOf(80, 75, 3, 4))) {
                val temporary = File.createTempFile("shiori-import-", ".zip", tempDirectory)
                try {
                    // ZIP readers that only walk local entries can accept an interrupted export.
                    // A seekable copy lets ZipFile require a complete directory before any restore.
                    temporary.outputStream().buffered().use { output ->
                        source.copyBounded(output, MAX_ARCHIVE + 8 * 1024 * 1024, checkActive)
                    }
                    BookmarkFileFormat.ZIP to readZip(temporary, checkActive)
                } finally {
                    temporary.delete()
                }
            } else {
                val bytes = source.readBounded(MAX_DOCUMENT, checkActive)
                val utf16 = count >= 2 && (
                    signature[0] == 0xff.toByte() && signature[1] == 0xfe.toByte() ||
                        signature[0] == 0xfe.toByte() && signature[1] == 0xff.toByte()
                    )
                val text = bytes.toString(if (utf16) Charsets.UTF_16 else Charsets.UTF_8)
                    .trimStart('\uFEFF', ' ', '\r', '\n', '\t')
                when {
                    text.startsWith("{") -> BookmarkFileFormat.JSON to readJson(text) { null }
                    text.startsWith("<") -> BookmarkFileFormat.HTML to readHtml(bytes, checkActive)
                    else -> throw IllegalArgumentException("Choose a bookmark HTML file or a Shiori Standalone backup.")
                }
            }
        }

    fun write(output: OutputStream, format: BookmarkFileFormat, library: PortableLibrary) {
        require(library.bookmarks.size <= MAX_BOOKMARKS) { "Too many bookmarks for one file." }
        when (format) {
            BookmarkFileFormat.HTML -> output.write(documentBytes(writeHtml(library)))
            BookmarkFileFormat.JSON -> output.write(documentBytes(writeJson(library)))
            BookmarkFileFormat.ZIP -> writeZip(output, library)
        }
    }

    private fun readHtml(bytes: ByteArray, checkActive: () -> Unit): PortableLibrary {
        // Count markup starts before allocating a DOM. The byte check also covers UTF-16 exports.
        require(bytes.count { it == '<'.code.toByte() } <= MAX_HTML_MARKUP) {
            "The bookmark HTML contains too much markup."
        }
        checkActive()
        val document = try {
            Jsoup.parse(bytes.inputStream(), null, "")
        } catch (_: StackOverflowError) {
            throw IllegalArgumentException("The bookmark HTML is nested too deeply.")
        }

        val links = mutableListOf<Element>()
        var listDepth = 0
        var itemDepth = 0
        var descriptionDepth = 0
        var hasBookmarkItem = false
        document.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                require(depth <= MAX_HTML_DEPTH) { "The bookmark HTML is nested too deeply." }
                if (node !is Element) return
                when (node.normalName()) {
                    "dl" -> listDepth++
                    "dt" -> itemDepth++
                    "dd" -> descriptionDepth++
                    "a" -> if (listDepth > 0 && descriptionDepth == 0 && node.hasAttr("href")) {
                        checkActive()
                        require(links.size < MAX_BOOKMARKS) { "Too many bookmarks for one file." }
                        links.add(node)
                        if (itemDepth > 0) hasBookmarkItem = true
                    }
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (node !is Element) return
                when (node.normalName()) {
                    "dl" -> listDepth--
                    "dt" -> itemDepth--
                    "dd" -> descriptionDepth--
                }
            }
        })
        require(hasBookmarkItem || document.childNodes().any {
            it is DocumentType && it.name().equals("netscape-bookmark-file-1", ignoreCase = true)
        }) { "This is not a browser bookmark file." }

        val bookmarks = links.mapNotNull { link ->
            checkActive()
            val url = portableUrl(link.attr("href")) ?: return@mapNotNull null
            val folders = link.parents().filter { it.normalName() == "dl" }.mapNotNull { list ->
                val heading = generateSequence(list.previousElementSibling()) { it.previousElementSibling() }
                    .firstOrNull { it.normalName() != "p" }
                when (heading?.normalName()) {
                    "h3" -> heading
                    "dt" -> heading.children().firstOrNull { it.normalName() == "h3" }
                    else -> null
                }
                    ?.text()?.takeIf(String::isNotBlank)
            }
            val description = sequenceOf(link.nextElementSibling(), link.parent()?.nextElementSibling())
                .filterNotNull().firstOrNull { it.normalName() == "dd" }
                ?.text().orEmpty()
            PortableBookmark(
                url = url,
                title = link.text(),
                excerpt = description,
                created = fromEpoch(link.attr("add_date")),
                modified = fromEpoch(link.attr("last_modified")),
                tags = (link.attr("tags").split(',') + folders).map(String::trim).filter(String::isNotEmpty),
            )
        }
        return PortableLibrary(bookmarks, skipped = links.size - bookmarks.size)
    }

    private fun writeHtml(library: PortableLibrary): String = buildString {
        appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        appendLine("<TITLE>Bookmarks</TITLE><H1>Bookmarks</H1><DL><p>")
        library.bookmarks.forEach { bookmark ->
            val link = Element("a").attr("href", bookmark.url).text(bookmark.title.ifBlank { bookmark.url })
            toEpoch(bookmark.created)?.let { link.attr("add_date", it.toString()) }
            toEpoch(bookmark.modified)?.let { link.attr("last_modified", it.toString()) }
            if (bookmark.tags.isNotEmpty()) link.attr("tags", bookmark.tags.joinToString(","))
            appendLine("    <DT>${link.outerHtml()}")
            if (bookmark.excerpt.isNotBlank()) appendLine("    <DD>${Element("span").text(bookmark.excerpt).html()}")
        }
        appendLine("</DL><p>")
    }

    private fun writeJson(library: PortableLibrary, zipped: Boolean = false): String = JsonObject().apply {
        addProperty("format", FORMAT)
        addProperty("version", VERSION)
        if (!zipped) add("tags", jsonStrings(library.tags))
        val records = JsonArray()
        library.bookmarks.forEachIndexed { index, bookmark ->
            val record = JsonObject().apply {
                addProperty("url", bookmark.url)
                addProperty("title", bookmark.title)
                addProperty("excerpt", bookmark.excerpt)
                addProperty("author", bookmark.author)
                addProperty("created", bookmark.created)
                addProperty("modified", bookmark.modified)
                add("tags", jsonStrings(bookmark.tags))
                if (bookmark.annotations.isNotEmpty()) {
                    add("annotations", JsonArray().apply { bookmark.annotations.forEach { add(it.toJson()) } })
                }
                if (zipped && bookmark.article != null) addProperty("article", "articles/${index + 1}.html")
                if (zipped && bookmark.image != null) addProperty("image", "images/${index + 1}.img")
            }
            records.add(record)
        }
        add("bookmarks", records)
    }.toString()

    private fun readJson(text: String, payload: (String) -> ByteArray?): PortableLibrary {
        val root = parseObject(text)
        checkVersion(root)
        val rows = root.get("bookmarks")?.requireArray("bookmarks")
            ?: throw IllegalArgumentException("Missing bookmarks.")
        require(rows.size() <= MAX_BOOKMARKS) { "Too many bookmarks for one file." }
        val bookmarks = rows.mapNotNull { element ->
            val row = element.requireObject("bookmark")
            val url = portableUrl(row.string("url"), allowUserInfo = true) ?: return@mapNotNull null
            val article = row.string("article").takeIf(String::isNotEmpty)?.let {
                require(it.startsWith("articles/")) { "Invalid offline article path." }
                requireNotNull(payload(it)) { "An offline article is missing from this backup." }.toString(Charsets.UTF_8)
            }
            val image = row.string("image").takeIf(String::isNotEmpty)?.let {
                require(it.startsWith("images/")) { "Invalid image path." }
                requireNotNull(payload(it)) { "An image is missing from this backup." }
            }
            PortableBookmark(
                url, row.string("title"), row.string("excerpt"), row.string("author"),
                row.string("created"), row.string("modified"), row.strings("tags"), article, image,
                row.get("annotations")?.takeUnless { it.isJsonNull }?.requireArray("annotations")
                    ?.map { it.requireObject("annotation").toBookmarkAnnotation() }.orEmpty(),
            )
        }
        return PortableLibrary(bookmarks, root.strings("tags"), skipped = rows.size() - bookmarks.size)
    }

    private fun writeZip(output: OutputStream, library: PortableLibrary) {
        val metadata = mapOf(
            "manifest.json" to """{"format":"$FORMAT","version":$VERSION}""".toByteArray(),
            "bookmarks.json" to documentBytes(writeJson(library, zipped = true)),
            "tags.json" to documentBytes(jsonStrings(library.tags).toString()),
            "settings.json" to documentBytes((library.settings ?: JsonObject()).toString()),
        )
        val assetsSize = library.bookmarks.sumOf { bookmark ->
            val articleSize = bookmark.article?.toByteArray()?.size ?: 0
            val imageSize = bookmark.image?.size ?: 0
            require(articleSize <= MAX_ARTICLE && imageSize <= MAX_IMAGE) { "A saved article or image exceeds the file size limit." }
            articleSize.toLong() + imageSize
        }
        require(assetsSize + metadata.values.sumOf { it.size.toLong() } <= MAX_ARCHIVE) {
            "This backup exceeds the file size limit."
        }
        ZipOutputStream(output).use { zip ->
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            metadata.forEach { (name, bytes) -> entry(name, bytes) }
            library.bookmarks.forEachIndexed { index, bookmark ->
                bookmark.article?.let { entry("articles/${index + 1}.html", it.toByteArray()) }
                bookmark.image?.let { entry("images/${index + 1}.img", it) }
            }
        }
    }

    private fun readZip(file: File, checkActive: () -> Unit): PortableLibrary = ZipFile(file).use { zip ->
        val files = mutableMapOf<String, ZipEntry>()
        var remaining = MAX_ARCHIVE.toLong()
        for (entry in zip.entries()) {
            checkActive()
            val name = entry.name
            val limit = when {
                name in listOf("manifest.json", "bookmarks.json", "tags.json", "settings.json") -> MAX_DOCUMENT
                payloadName.matches(name) && name.startsWith("articles/") && name.endsWith(".html") -> MAX_ARTICLE
                payloadName.matches(name) && name.startsWith("images/") && name.endsWith(".img") -> MAX_IMAGE
                else -> throw IllegalArgumentException("The ZIP contains an unexpected file.")
            }
            require(name !in files && files.size < MAX_BOOKMARKS * 2 + 4) { "Invalid ZIP directory." }
            require(entry.size in 0..minOf(remaining, limit.toLong())) { "The backup exceeds the file size limit." }
            remaining -= entry.size
            files[name] = entry
        }

        fun readEntry(entry: ZipEntry): ByteArray {
            val bytes = zip.getInputStream(entry).use { it.readBounded(entry.size.toInt(), checkActive) }
            require(bytes.size.toLong() == entry.size && CRC32().apply { update(bytes) }.value == entry.crc) {
                "The ZIP contains an incomplete or damaged entry."
            }
            return bytes
        }

        fun text(name: String) = readEntry(requireNotNull(files.remove(name)) {
            "The ZIP is missing $name."
        }).toString(Charsets.UTF_8)
        checkVersion(parseObject(text("manifest.json")))
        val tags = parseJson(text("tags.json")).requireArray("tags").map { it.requireString("tag") }
        val settings = parseObject(text("settings.json"))
        val library = readJson(text("bookmarks.json")) { name -> files.remove(name)?.let(::readEntry) }
        // Even entries for links skipped by the importer must be intact.
        files.values.forEach { readEntry(it) }
        library.copy(tags = tags, settings = settings)
    }

    private fun checkVersion(root: JsonObject) {
        require(root.string("format") == FORMAT && root.get("version")?.toString() == VERSION.toString()) {
            "This backup format or version is unsupported."
        }
    }

    private fun documentBytes(text: String) = text.toByteArray(Charsets.UTF_8).also {
        require(it.size <= MAX_DOCUMENT) { "The bookmark document exceeds the file size limit." }
    }

    private fun parseObject(text: String) = parseJson(text).requireObject("document")

    private fun parseJson(text: String): JsonElement = try {
        JsonParser.parseString(text)
    } catch (e: com.google.gson.JsonParseException) {
        throw IllegalArgumentException("The bookmark file contains invalid JSON.", e)
    }

    private fun fromEpoch(value: String): String {
        val epoch = value.trim().toLongOrNull() ?: return ""
        val instant = when (epoch) {
            in -9_999_999_999_999L..-1_000_000_000_000L,
            in 1_000_000_000_000L..9_999_999_999_999L -> Instant.ofEpochMilli(epoch)
            in -62_135_596_800L..253_402_300_799L -> Instant.ofEpochSecond(epoch)
            else -> return ""
        }
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).format(SERVER_TIMESTAMP)
    }

    private fun toEpoch(value: String): Long? =
        runCatching { LocalDateTime.parse(value, SERVER_TIMESTAMP).toEpochSecond(ZoneOffset.UTC) }.getOrNull()
}

internal fun normalizedBookmarkUrl(value: String): String =
    (portableUrl(value, allowUserInfo = true) ?: value.trim()).substringBefore('#')

internal fun portableUrl(value: String, allowUserInfo: Boolean = false): String? {
    val trimmed = value.trim()
    trimmed.toHttpUrlOrNull()?.let { url ->
        return url.toString().takeIf { allowUserInfo || (url.username.isEmpty() && url.password.isEmpty()) }
    }
    val ftp = runCatching { URI(trimmed) }.getOrNull()
    if (!ftp?.scheme.equals("ftp", ignoreCase = true) || ftp?.host == null ||
        (!allowUserInfo && ftp.rawUserInfo != null)
    ) return null
    return buildString {
        append("ftp://")
        ftp.rawUserInfo?.let { append(it).append('@') }
        append(ftp.host.lowercase(Locale.ROOT))
        if (ftp.port != -1 && ftp.port != 21) append(':').append(ftp.port)
        append(ftp.rawPath)
        ftp.rawQuery?.let { append('?').append(it) }
        ftp.rawFragment?.let { append('#').append(it) }
    }
}

private fun BookmarkAnnotation.toJson() = JsonObject().apply {
    startOffset?.let { addProperty("startOffset", it) }
    endOffset?.let { addProperty("endOffset", it) }
    quote?.let { addProperty("quote", it) }
    prefixContext?.let { addProperty("prefixContext", it) }
    suffixContext?.let { addProperty("suffixContext", it) }
    color?.let { addProperty("color", it.name) }
    note?.let { addProperty("note", it) }
    addProperty("createdAt", createdAt)
    addProperty("updatedAt", updatedAt)
}

private fun JsonObject.toBookmarkAnnotation(): BookmarkAnnotation {
    fun offset(key: String) = get(key)?.takeUnless { it.isJsonNull }?.let {
        require(it.isJsonPrimitive && it.asJsonPrimitive.isNumber) { "Expected a number for $key." }
        requireNotNull(it.asString.toIntOrNull()) { "Invalid annotation offset." }
    }
    fun optional(key: String) = get(key)?.takeUnless { it.isJsonNull }?.requireString(key)
    val created = validTimestamp(string("createdAt")) ?: serverTimestampNow()
    return BookmarkAnnotation(
        bookmarkId = 0,
        startOffset = offset("startOffset"),
        endOffset = offset("endOffset"),
        quote = optional("quote"),
        prefixContext = optional("prefixContext"),
        suffixContext = optional("suffixContext"),
        color = optional("color")?.let(HighlightColor::valueOf),
        note = optional("note")?.takeIf(String::isNotBlank),
        createdAt = created,
        updatedAt = validTimestamp(string("updatedAt")) ?: created,
    )
}

private fun JsonElement.requireObject(field: String): JsonObject {
    require(isJsonObject) { "Expected a JSON object for $field." }
    return asJsonObject
}

private fun JsonElement.requireArray(field: String): JsonArray {
    require(isJsonArray) { "Expected a JSON array for $field." }
    return asJsonArray
}

private fun JsonElement.requireString(field: String): String {
    require(isJsonPrimitive && asJsonPrimitive.isString) { "Expected text for $field." }
    return asString
}

internal fun JsonObject.string(key: String) =
    get(key)?.takeUnless { it.isJsonNull }?.requireString(key).orEmpty()

private fun JsonObject.strings(key: String) =
    get(key)?.requireArray(key)?.map { it.requireString(key) }.orEmpty()
private fun jsonStrings(values: List<String>) = JsonArray().apply { values.forEach { add(it) } }

private fun InputStream.readBounded(limit: Int, checkActive: () -> Unit): ByteArray =
    ByteArrayOutputStream().also { copyBounded(it, limit, checkActive) }.toByteArray()

private fun InputStream.copyBounded(output: OutputStream, limit: Int, checkActive: () -> Unit) {
    var remaining = limit
    val buffer = ByteArray(8192)
    while (true) {
        checkActive()
        val length = read(buffer)
        if (length == -1) return
        require(length <= remaining) { "The backup exceeds the file size limit." }
        output.write(buffer, 0, length)
        remaining -= length
    }
}
