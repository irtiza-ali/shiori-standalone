package com.desarrollodroide.data.backup

import androidx.room.withTransaction
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.data.local.preferences.LibrarySettings
import com.desarrollodroide.data.local.preferences.ReaderStyle
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.BookmarkWithTags
import com.desarrollodroide.data.mapper.toEntityModel
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity
import com.desarrollodroide.data.local.room.entity.TagEntity
import com.desarrollodroide.data.mapper.toDomainModel
import com.desarrollodroide.data.repository.nextStandaloneBookmarkId
import com.desarrollodroide.data.website.ArticleExtractor
import com.desarrollodroide.data.website.BookmarkThumbnails
import com.desarrollodroide.data.website.articleWordCount
import com.desarrollodroide.data.website.rasterImageMime
import com.desarrollodroide.model.SERVER_TIMESTAMP
import com.desarrollodroide.model.Tag
import com.desarrollodroide.model.serverTimestampNow
import com.google.gson.JsonObject
import com.desarrollodroide.data.local.room.entity.toEntity
import com.desarrollodroide.data.local.room.entity.BookmarkAnnotationEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import java.util.Locale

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
    private val thumbnails: BookmarkThumbnails,
) {
    private val bookmarks = database.bookmarksDao()
    private val tags = database.tagDao()
    private val annotations = database.annotationsDao()
    private val articles = database.bookmarkHtmlDao()
    private val operations = Mutex()

    suspend fun export(format: BookmarkFileFormat, openOutput: () -> OutputStream): Int =
        withContext(Dispatchers.IO) {
            operations.withLock {

                val temporary = File.createTempFile("shiori-export-", ".tmp", cacheDir)
                try {
                    val count = temporary.outputStream().buffered().use { writeSnapshot(it, format) }
                    openOutput().use { output -> temporary.inputStream().use { it.copyTo(output) } }
                    count
                } finally {
                    temporary.delete()
                }
            }
        }

    suspend fun prepare(openInput: () -> InputStream): PreparedBookmarkImport =
        withContext(Dispatchers.IO) {
            val context = coroutineContext
            val (format, library) = openInput().use { input ->
                BookmarkFiles.read(input, cacheDir, prepareBookmark = { bookmark ->
                    context.ensureActive()
                    val article = bookmark.article?.let(ArticleExtractor::sanitizeRestoredHtml)?.takeIf(String::isNotBlank)
                    require(article == null || article.toByteArray().size <= BookmarkFiles.MAX_ARTICLE) {
                        "A saved article exceeds the size limit."
                    }
                    val image = bookmark.image?.takeIf { rasterImageMime(it) != null }
                    if (article == null && image == null && bookmark.article == null && bookmark.image == null) bookmark
                    else bookmark.copy(article = article, image = image)
                }) { context.ensureActive() }
            }
            require(library.bookmarks.isNotEmpty() || library.skipped == 0) { "No supported links were found." }
            library.settings?.let { BackupSettings.parse(it) }
            PreparedBookmarkImport(format, library)
        }

    suspend fun restore(prepared: PreparedBookmarkImport, replace: Boolean): BookmarkImportResult =
        withContext(Dispatchers.IO) {
            require(!replace || prepared.canReplace)
            operations.withLock {
                val source = prepared.library
                val settings = source.settings?.let(BackupSettings::parse)
                var added = 0
                var merged = 0
                val imageUrlsToCheck = mutableListOf<String>()
                val tagIndex = try {
                    database.withTransaction {
                        var lastId = bookmarks.maxLocalBookmarkId()
                        if (replace) {
                            imageUrlsToCheck.addAll(bookmarks.localImageUrls())
                            articles.deleteAll()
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
                        val byUrl = bookmarks.getAllWithTags().first().associateByTo(mutableMapOf()) { it.bookmark.normalizedUrl }
                        val annotationKeys = if (!replace && source.bookmarks.any { it.annotations.isNotEmpty() }) {
                            annotations.getAll().mapTo(mutableSetOf()) { it.identity() }
                        } else mutableSetOf()
                        val restoredCounts = mutableMapOf<BookmarkAnnotationEntity, Int>()
                        val pendingAnnotations = mutableListOf<BookmarkAnnotationEntity>()
                        val pendingRows = mutableListOf<BookmarkWithTags>()
                        val ownedArticleIds = if (!replace && source.bookmarks.any { it.article != null }) {
                            articles.getOwnedArticleIds().toMutableSet()
                        } else mutableSetOf()
                        val pendingArticles = mutableMapOf<Int, BookmarkHtmlEntity>()
                        suspend fun flush() {
                            if (pendingRows.isEmpty()) return
                            bookmarks.insertPageWithTags(pendingRows)
                            if (pendingArticles.isNotEmpty()) articles.insertOrUpdateAll(pendingArticles.values.toList())
                            if (pendingAnnotations.isNotEmpty()) annotations.insertAll(pendingAnnotations)
                            pendingAnnotations.clear()
                            pendingRows.clear()
                            pendingArticles.clear()
                        }
                        for (incoming in source.bookmarks) {
                            currentCoroutineContext().ensureActive()
                            val key = normalizedBookmarkUrl(incoming.url)
                            val cached = byUrl[key]
                            val local = cached?.bookmark
                            val incomingTags = incoming.tags.filter(String::isNotBlank).map { resolve(it) }
                            val allTags = (cached?.tags.orEmpty() + incomingTags.map { it.toEntityModel() }).distinctBy { it.id }
                            val id = local?.id ?: nextStandaloneBookmarkId(lastId).also { lastId = it }
                            val existingArticle = id in ownedArticleIds
                            val article = incoming.article?.takeUnless { existingArticle }
                            val existingImage = local?.imageURL.orEmpty()
                            val needsImage = existingImage.isEmpty() ||
                                (existingImage.startsWith("file:") && thumbnails.ownedFile(existingImage)?.isFile != true)
                            val image = incoming.image?.takeIf { needsImage }?.let { bytes ->
                                thumbnails.write(bytes).also { imageUrlsToCheck += it }
                            }
                            if (image != null && existingImage.isNotEmpty()) imageUrlsToCheck += existingImage
                            val now = serverTimestampNow()
                            val row = (local ?: BookmarkEntity(
                                id = id, url = incoming.url, title = incoming.title.ifBlank { incoming.url },
                                excerpt = incoming.excerpt, author = incoming.author,
                                createdAt = validTimestamp(incoming.created) ?: now,
                                modified = validTimestamp(incoming.modified) ?: validTimestamp(incoming.created) ?: now,
                                imageURL = "", hasContent = false,
                            )).copy(
                                title = local?.title?.takeUnless { it.isBlank() || it == local.url }
                                    ?: incoming.title.ifBlank { local?.url ?: incoming.url },
                                excerpt = local?.excerpt?.takeIf(String::isNotBlank) ?: incoming.excerpt,
                                author = local?.author?.takeIf(String::isNotBlank) ?: incoming.author,
                                imageURL = image ?: local?.imageURL.orEmpty(),
                                hasContent = article != null || existingArticle || local?.hasContent == true,
                                wordCount = article?.let(::articleWordCount) ?: local?.wordCount ?: 0,
                                articleRequestKey = if (article == null) local?.articleRequestKey else null,
                            )
                            val withTags = BookmarkWithTags(row, allTags)
                            pendingRows += withTags
                            if (article != null) {
                                pendingArticles[id] = BookmarkHtmlEntity(id, row.url, article)
                                ownedArticleIds += id
                            }
                            val countsInRecord = mutableMapOf<BookmarkAnnotationEntity, Int>()
                            incoming.annotations.forEach { annotation ->
                                val entity = annotation.copy(id = 0, bookmarkId = id).toEntity()
                                val identity = entity.identity()
                                val shouldInsert = if (replace) {
                                    // Preserve repeated notes in one record, while coalescing
                                    // copies of that record imported under the same URL.
                                    val count = countsInRecord.getOrDefault(identity, 0) + 1
                                    countsInRecord[identity] = count
                                    if (count > restoredCounts.getOrDefault(identity, 0)) {
                                        restoredCounts[identity] = count
                                        true
                                    } else false
                                } else annotationKeys.add(identity)
                                if (shouldInsert) pendingAnnotations += entity
                            }
                            if (pendingRows.size >= 200) flush()
                            byUrl[key] = withTags
                            if (local == null) added++ else merged++
                        }
                        flush()
                        knownTags
                    }
                } finally {
                    thumbnails.deleteUnreferenced(bookmarks, imageUrlsToCheck)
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

    private suspend fun writeSnapshot(output: OutputStream, format: BookmarkFileFormat): Int {
        val full = format == BookmarkFileFormat.ZIP
        val settings = if (full) backupSettings() else null
        return database.withTransaction {
            val notesByBookmark = if (format != BookmarkFileFormat.HTML) annotations.getAll().groupBy { it.bookmarkId }
            else emptyMap()
            val rows = bookmarks.getAllWithTags().first().sortedBy { it.bookmark.id }
            val records = rows.map { (row, tags) ->
                PortableBookmark(
                    row.url, row.title, row.excerpt, row.author, row.createdAt, row.modified,
                    tags.map { it.name },
                    annotations = notesByBookmark[row.id].orEmpty().map { it.toDomain().copy(id = 0, bookmarkId = 0) },
                )
            }
            val library = PortableLibrary(records, tags.getAllTags().first().map { it.name }.sorted(), settings)
            if (full) {
                BookmarkFiles.ZipBackupWriter(output).use { writer ->
                    var index = 0
                    rows.chunked(12).forEach { batch ->
                        val ids = batch.mapNotNull { it.bookmark.id.takeIf { _ -> it.bookmark.hasContent } }
                        val htmlById = if (ids.isEmpty()) emptyMap()
                        else articles.getBookmarkHtmlBatch(ids).associateBy { it.id }
                        for ((row) in batch) {
                            currentCoroutineContext().ensureActive()
                            val article = htmlById[row.id]?.takeIf { it.url == row.url }?.readableContentHtml
                            writer.writeAssets(index++, article, cachedImage(row.imageURL))
                        }
                    }
                    writer.writeMetadata(library)
                }
            } else {
                BookmarkFiles.write(output, format, library)
            }
            rows.size
        }
    }

    private fun cachedImage(url: String): ByteArray? {
        if (!url.startsWith("file:")) return null
        return runCatching {
            val file = thumbnails.ownedFile(url) ?: return null
            if (file.length() !in 1L..BookmarkFiles.MAX_IMAGE.toLong()) null
            else file.readBytes().takeIf { rasterImageMime(it) != null }
        }.getOrNull()
    }

    private suspend fun backupSettings() = JsonObject().apply {
        val (theme, dynamicColors) = preferences.getAppearance()
        addProperty("theme", theme.name)
        addProperty("dynamicColors", dynamicColors)
        addProperty("compactView", preferences.compactViewFlow.first())
        addProperty("twoPane", preferences.useTwoPaneLayoutFlow.first())
        addProperty("autoAdd", preferences.autoAddBookmarkFlow.first())
        addProperty("autoDownloadArticles", preferences.autoDownloadArticlesFlow.first())
        addProperty("readerFontSize", preferences.readerFontSizeFlow.first().name)
        addProperty("readerStyle", preferences.readerStyleFlow.first().encode())
        addProperty("lastHighlightColor", preferences.lastHighlightColor.first().name)
        addProperty("hiddenTag", preferences.hideTagFlow.first()?.name)
    }

    private suspend fun restoreSettings(settings: BackupSettings?, tagIndex: Map<String, TagEntity>) {
        val hiddenTag = settings?.hiddenTag?.let { tagIndex[tagKey(it)]?.toDomainModel() }
        preferences.restoreLibrarySettings(settings?.preferences, hiddenTag)
    }
}

private data class BackupSettings(val preferences: LibrarySettings, val hiddenTag: String?) {
    companion object {
        fun parse(source: JsonObject): BackupSettings {
            fun boolean(key: String) = source.get(key)?.let {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) { "Invalid backup settings." }
                it.asBoolean
            }
            return BackupSettings(
                LibrarySettings(
                    theme = source.string("theme").takeIf(String::isNotEmpty)?.let(ThemeMode::valueOf),
                    dynamicColors = boolean("dynamicColors"),
                    compactView = boolean("compactView"),
                    twoPane = boolean("twoPane"),
                    autoAdd = boolean("autoAdd"),
                    autoDownloadArticles = boolean("autoDownloadArticles"),
                    readerFontSize = ReaderFontSize.fromStoredName(source.string("readerFontSize")),
                    readerStyle = source.string("readerStyle").takeIf(String::isNotEmpty)?.let(ReaderStyle::decode),
                    highlightColor = source.string("lastHighlightColor").let { name ->
                        HighlightColor.entries.firstOrNull { it.name == name }
                    },
                ),
                source.string("hiddenTag").takeIf(String::isNotBlank),
            )
        }
    }
}

private fun tagKey(name: String) = name.trim().lowercase(Locale.ROOT)
private fun BookmarkAnnotationEntity.identity() = copy(id = 0, createdAt = "", updatedAt = "")

internal fun validTimestamp(value: String) = value.takeIf {
    runCatching { LocalDateTime.parse(it, SERVER_TIMESTAMP) }.isSuccess
}


// Fresh files can belong to a backup operation in the current process.
fun removeStaleBackupFiles(cacheDir: File) {
    val cutoff = System.currentTimeMillis() - java.util.concurrent.TimeUnit.DAYS.toMillis(1)
    cacheDir.listFiles { file ->
        val name = file.name
        ((name.startsWith("shiori-export-") && name.endsWith(".tmp")) ||
            (name.startsWith("shiori-import-") && name.endsWith(".zip"))) &&
            file.isFile && file.lastModified() in 1 until cutoff
    }?.forEach { it.delete() }
}
