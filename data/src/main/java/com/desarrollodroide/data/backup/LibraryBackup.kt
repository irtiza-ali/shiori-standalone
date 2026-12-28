package com.desarrollodroide.data.backup

import androidx.room.withTransaction
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity
import com.desarrollodroide.data.local.room.entity.TagEntity
import com.desarrollodroide.data.mapper.toDomainModel
import com.desarrollodroide.data.website.ArticleExtractor
import com.desarrollodroide.data.website.rasterImageMime
import com.desarrollodroide.model.SERVER_TIMESTAMP
import com.desarrollodroide.model.Tag
import com.desarrollodroide.model.serverTimestampNow
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.time.LocalDateTime
import java.util.Locale
import java.util.UUID

class PreparedBookmarkImport internal constructor(
    val format: BookmarkFileFormat,
    internal val library: PortableLibrary,
) {
    val bookmarks get() = library.bookmarks.size
    val skipped get() = library.skipped
    val canReplace get() = format == BookmarkFileFormat.ZIP && skipped == 0
}

data class BookmarkImportResult(
    val added: Int,
    val merged: Int,
    val skipped: Int,
    val settingsRestored: Boolean = true,
)

class LibraryBackup(
    private val database: BookmarksDatabase,
    private val preferences: SettingsPreferenceDataSource,
    private val cacheDir: File,
) {
    private val bookmarks = database.bookmarksDao()
    private val tags = database.tagDao()
    private val articles = database.bookmarkHtmlDao()
    private val operations = Mutex()

    suspend fun export(format: BookmarkFileFormat, openOutput: () -> OutputStream): Int =
        withContext(Dispatchers.IO) {
            operations.withLock {
                val snapshot = snapshot(format == BookmarkFileFormat.ZIP)
                val temporary = File.createTempFile("shiori-export-", ".tmp", cacheDir)
                try {
                    temporary.outputStream().buffered().use { BookmarkFiles.write(it, format, snapshot) }
                    openOutput().use { output -> temporary.inputStream().use { it.copyTo(output) } }
                } finally {
                    temporary.delete()
                }
                snapshot.bookmarks.size
            }
        }

    suspend fun prepare(openInput: () -> InputStream): PreparedBookmarkImport =
        withContext(Dispatchers.IO) {
            val context = coroutineContext
            val (format, library) = openInput().use { input ->
                BookmarkFiles.read(input, cacheDir) { context.ensureActive() }
            }
            require(library.bookmarks.isNotEmpty() || library.skipped == 0) { "No supported links were found." }
            library.settings?.let { BackupSettings.parse(it) }
            val cleaned = library.bookmarks.map { bookmark ->
                ensureActive()
                val article = bookmark.article?.let(ArticleExtractor::sanitizeRestoredHtml)?.takeIf(String::isNotBlank)
                require(article == null || article.toByteArray().size <= BookmarkFiles.MAX_ARTICLE) {
                    "A saved article exceeds the size limit."
                }
                val image = bookmark.image?.takeIf { rasterImageMime(it) != null }
                bookmark.copy(article = article, image = image)
            }
            PreparedBookmarkImport(format, library.copy(bookmarks = cleaned))
        }

    suspend fun restore(prepared: PreparedBookmarkImport, replace: Boolean): BookmarkImportResult =
        withContext(Dispatchers.IO) {
            require(!replace || prepared.canReplace)
            operations.withLock {
                val source = prepared.library
                val settings = source.settings?.let(BackupSettings::parse)
                var added = 0
                var merged = 0
                val tagIndex = database.withTransaction {
                    var lastId = bookmarks.maxBookmarkId()
                    if (replace) {
                        articles.deleteAll()
                        bookmarks.clearBookmarkTagCrossRefs()
                        bookmarks.deleteAll()
                        tags.deleteAllTags()
                    }
                    val knownTags = tags.getAllTags().first().associateByTo(mutableMapOf()) { tagKey(it.name) }
                    suspend fun resolve(name: String): Tag {
                        val key = tagKey(name)
                        val row = knownTags[key] ?: TagEntity(0, name.trim(), 0).let {
                            it.copy(id = Math.toIntExact(tags.insertLocalTag(it))).also { tag -> knownTags[key] = tag }
                        }
                        return row.toDomainModel()
                    }
                    for (name in source.tags.filter(String::isNotBlank)) resolve(name)
                    val byUrl = bookmarks.getAll().first().associateByTo(mutableMapOf()) { identity(it.url) }
                    for (incoming in source.bookmarks) {
                        ensureActive()
                        val key = identity(incoming.url)
                        val local = byUrl[key]
                        val incomingTags = incoming.tags.filter(String::isNotBlank).map { resolve(it) }
                        val allTags = (local?.tags.orEmpty() + incomingTags).distinctBy { it.id }
                        val id = local?.id ?: Math.incrementExact(lastId).also { lastId = it }
                        val existingArticle = if (local != null && incoming.article != null) {
                            articles.getBookmarkHtml(local.id)
                                ?.takeIf { it.url == local.url && it.readableContentHtml.isNotBlank() }
                        } else null
                        val article = incoming.article?.takeUnless { existingArticle != null }
                        val image = if (local?.imageURL.isNullOrEmpty()) incoming.image?.let(::restoreImage) else null
                        val now = serverTimestampNow()
                        val row = (local ?: BookmarkEntity(
                            id = id, url = incoming.url, title = incoming.title.ifBlank { incoming.url },
                            excerpt = incoming.excerpt, author = incoming.author, isPublic = 0,
                            createdAt = validTimestamp(incoming.created) ?: now,
                            modified = validTimestamp(incoming.modified) ?: validTimestamp(incoming.created) ?: now,
                            imageURL = "", hasContent = false, hasArchive = false, hasEbook = false,
                            tags = emptyList(), createArchive = false, createEbook = false,
                        )).copy(
                            title = local?.title?.takeUnless { it.isBlank() || it == local.url }
                                ?: incoming.title.ifBlank { local?.url ?: incoming.url },
                            excerpt = local?.excerpt?.takeIf(String::isNotBlank) ?: incoming.excerpt,
                            author = local?.author?.takeIf(String::isNotBlank) ?: incoming.author,
                            tags = allTags,
                            imageURL = image ?: local?.imageURL.orEmpty(),
                            hasContent = article != null || existingArticle != null || local?.hasContent == true,
                            articleRequestKey = if (article == null) local?.articleRequestKey else null,
                        )
                        bookmarks.insertPageWithTags(listOf(row))
                        if (article != null) articles.insertOrUpdate(BookmarkHtmlEntity(id, row.url, article))
                        byUrl[key] = row
                        if (local == null) added++ else merged++
                    }
                    knownTags
                }
                val settingsRestored = if (replace) {
                    try {
                        restoreSettings(settings, tagIndex)
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                } else true
                BookmarkImportResult(added, merged, source.skipped, settingsRestored)
            }
        }

    private suspend fun snapshot(full: Boolean): PortableLibrary {
        val settings = if (full) backupSettings() else null
        return database.withTransaction {
            var assetBytes = 0L
            val rows = bookmarks.getAll().first().sortedBy { it.id }.map { row ->
                val article = if (full && row.hasContent) {
                    articles.getBookmarkHtml(row.id)?.takeIf { it.url == row.url }?.readableContentHtml
                } else null
                val image = if (full) cachedImage(row.imageURL) else null
                assetBytes += (article?.toByteArray()?.size ?: 0) + (image?.size ?: 0)
                require(assetBytes <= 48L * 1024 * 1024) { "This library exceeds the ZIP backup size limit." }
                PortableBookmark(
                    row.url, row.title, row.excerpt, row.author, row.createdAt, row.modified,
                    row.tags.map { it.name }, article, image,
                )
            }
            PortableLibrary(rows, tags.getAllTags().first().map { it.name }.sorted(), settings)
        }
    }

    private fun cachedImage(url: String): ByteArray? {
        if (!url.startsWith("file:")) return null
        return runCatching {
            val file = File(URI(url)).canonicalFile
            if (file.parentFile != cacheDir.canonicalFile || !file.name.startsWith("website-") ||
                file.length() !in 1L..BookmarkFiles.MAX_IMAGE.toLong()
            ) null else file.readBytes().takeIf { rasterImageMime(it) != null }
        }.getOrNull()
    }

    private fun restoreImage(bytes: ByteArray): String =
        File(cacheDir, "website-${UUID.randomUUID()}.img").apply { writeBytes(bytes) }.toURI().toString()

    private suspend fun backupSettings() = JsonObject().apply {
        addProperty("theme", preferences.getThemeMode().name)
        addProperty("dynamicColors", preferences.getUseDynamicColors())
        addProperty("compactView", preferences.compactViewFlow.first())
        addProperty("twoPane", preferences.useTwoPaneLayoutFlow.first())
        addProperty("autoAdd", preferences.autoAddBookmarkFlow.first())
        addProperty("autoDownloadArticles", preferences.autoDownloadArticlesFlow.first())
        addProperty("readerFontSize", preferences.readerFontSizeFlow.first().name)
        addProperty("hiddenTag", preferences.hideTagFlow.first()?.name)
    }

    private suspend fun restoreSettings(settings: BackupSettings?, tagIndex: Map<String, TagEntity>) {
        preferences.setSelectedCategories(emptyList())
        preferences.setHideTag(settings?.hiddenTag?.let { tagIndex[tagKey(it)]?.toDomainModel() })
        settings?.theme?.let(preferences::setTheme)
        settings?.dynamicColors?.let(preferences::setUseDynamicColors)
        settings?.compactView?.let { preferences.setCompactView(it) }
        settings?.twoPane?.let { preferences.setUseTwoPaneLayout(it) }
        settings?.autoAdd?.let { preferences.setAutoAddBookmark(it) }
        settings?.autoDownloadArticles?.let { preferences.setAutoDownloadArticles(it) }
        settings?.readerFontSize?.let { preferences.setReaderFontSize(it) }
    }
}

private data class BackupSettings(
    val theme: ThemeMode?,
    val dynamicColors: Boolean?,
    val compactView: Boolean?,
    val twoPane: Boolean?,
    val autoAdd: Boolean?,
    val autoDownloadArticles: Boolean?,
    val readerFontSize: ReaderFontSize?,
    val hiddenTag: String?,
) {
    companion object {
        fun parse(source: JsonObject): BackupSettings {
            fun boolean(key: String) = source.get(key)?.let {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) { "Invalid backup settings." }
                it.asBoolean
            }
            return BackupSettings(
                source.string("theme").takeIf(String::isNotEmpty)?.let(ThemeMode::valueOf),
                boolean("dynamicColors"), boolean("compactView"), boolean("twoPane"), boolean("autoAdd"),
                boolean("autoDownloadArticles"),
                ReaderFontSize.fromStoredName(source.string("readerFontSize")),
                source.string("hiddenTag").takeIf(String::isNotBlank),
            )
        }
    }
}

private fun tagKey(name: String) = name.trim().lowercase(Locale.ROOT)
private fun identity(url: String) = (portableUrl(url, allowUserInfo = true) ?: url.trim()).substringBefore('#')
private fun validTimestamp(value: String) = value.takeIf {
    runCatching { LocalDateTime.parse(it, SERVER_TIMESTAMP) }.isSuccess
}
