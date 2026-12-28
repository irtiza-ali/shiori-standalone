package com.desarrollodroide.data.backup

import com.desarrollodroide.model.SERVER_TIMESTAMP
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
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
                val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\r', '\n', '\t')
                when {
                    text.startsWith("{") -> BookmarkFileFormat.JSON to readJson(text) { null }
                    text.startsWith("<") || signature.take(2).map { it.toInt() and 255 } in
                        listOf(listOf(255, 254), listOf(254, 255)) ->
                        BookmarkFileFormat.HTML to readHtml(bytes)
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

    private fun readHtml(bytes: ByteArray): PortableLibrary {
        val document = Jsoup.parse(bytes.inputStream(), null, "")
        require(document.childNodes().any { it is org.jsoup.nodes.DocumentType &&
            it.name().equals("netscape-bookmark-file-1", ignoreCase = true) } ||
            document.selectFirst("dl dt a[href]") != null) { "This is not a browser bookmark file." }
        val links = document.select("dl a[href]")
        require(links.size <= MAX_BOOKMARKS) { "Too many bookmarks for one file." }
        val bookmarks = links.mapNotNull { link ->
            val url = portableUrl(link.attr("href")) ?: return@mapNotNull null
            val folders = link.parents().filter { it.normalName() == "dl" }.mapNotNull { list ->
                list.previousElementSibling()?.takeIf { it.normalName() in listOf("h3", "dt") }
                    ?.let { if (it.normalName() == "h3") it else it.children().firstOrNull { child -> child.normalName() == "h3" } }
                    ?.text()?.takeIf(String::isNotBlank)
            }
            val description = sequenceOf(link.nextElementSibling(), link.parent()?.nextElementSibling())
                .filterNotNull().firstOrNull { it.normalName() == "dd" }
                ?.ownText().orEmpty()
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
        val rows = root.getAsJsonArray("bookmarks") ?: throw IllegalArgumentException("Missing bookmarks.")
        require(rows.size() <= MAX_BOOKMARKS) { "Too many bookmarks for one file." }
        val bookmarks = rows.mapNotNull { element ->
            val row = element.asJsonObject
            val url = portableUrl(row.string("url"), allowUserInfo = true) ?: return@mapNotNull null
            val article = row.string("article").takeIf(String::isNotEmpty)?.let {
                require(it.startsWith("articles/"))
                requireNotNull(payload(it)) { "An offline article is missing from this backup." }.toString(Charsets.UTF_8)
            }
            val image = row.string("image").takeIf(String::isNotEmpty)?.let {
                require(it.startsWith("images/"))
                requireNotNull(payload(it)) { "An image is missing from this backup." }
            }
            PortableBookmark(
                url, row.string("title"), row.string("excerpt"), row.string("author"),
                row.string("created"), row.string("modified"), row.strings("tags"), article, image,
            )
        }
        return PortableLibrary(bookmarks, root.strings("tags"), skipped = rows.size() - bookmarks.size)
    }

    private fun writeZip(output: OutputStream, library: PortableLibrary) {
        ZipOutputStream(output).use { zip ->
            var remaining = MAX_ARCHIVE
            fun entry(name: String, bytes: ByteArray, limit: Int = MAX_DOCUMENT) {
                require(bytes.size <= limit && bytes.size <= remaining) { "This backup exceeds the file size limit." }
                remaining -= bytes.size
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            entry("manifest.json", """{"format":"$FORMAT","version":$VERSION}""".toByteArray())
            entry("bookmarks.json", documentBytes(writeJson(library, zipped = true)))
            entry("tags.json", jsonStrings(library.tags).toString().toByteArray())
            entry("settings.json", (library.settings ?: JsonObject()).toString().toByteArray())
            library.bookmarks.forEachIndexed { index, bookmark ->
                bookmark.article?.let { entry("articles/${index + 1}.html", it.toByteArray(), MAX_ARTICLE) }
                bookmark.image?.let { entry("images/${index + 1}.img", it, MAX_IMAGE) }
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
        val tags = JsonParser.parseString(text("tags.json")).asJsonArray.map { it.asString }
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

    private fun parseObject(text: String) = JsonParser.parseString(text).asJsonObject

    private fun fromEpoch(value: String): String = value.toLongOrNull()?.let { seconds ->
        runCatching { LocalDateTime.ofInstant(Instant.ofEpochSecond(seconds), ZoneOffset.UTC).format(SERVER_TIMESTAMP) }.getOrNull()
    }.orEmpty()

    private fun toEpoch(value: String): Long? =
        runCatching { LocalDateTime.parse(value, SERVER_TIMESTAMP).toEpochSecond(ZoneOffset.UTC) }.getOrNull()
}

internal fun portableUrl(value: String, allowUserInfo: Boolean = false): String? {
    val trimmed = value.trim()
    trimmed.toHttpUrlOrNull()?.let { url ->
        return url.toString().takeIf { allowUserInfo || (url.username.isEmpty() && url.password.isEmpty()) }
    }
    val ftp = runCatching { URI(trimmed) }.getOrNull()
    return trimmed.takeIf {
        ftp?.scheme.equals("ftp", ignoreCase = true) && ftp?.host != null &&
            (allowUserInfo || ftp.userInfo == null)
    }
}

internal fun JsonObject.string(key: String) = get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
private fun JsonObject.strings(key: String) = getAsJsonArray(key)?.map { it.asString }.orEmpty()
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
