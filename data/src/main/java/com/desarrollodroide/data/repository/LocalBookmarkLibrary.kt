package com.desarrollodroide.data.repository

import androidx.room.withTransaction
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.desarrollodroide.common.result.ErrorHandler
import com.desarrollodroide.common.result.Result
import android.util.Log
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.room.dao.MAX_IDS_PER_STATEMENT
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.TagEntity
import com.desarrollodroide.data.mapper.toDomainModel
import com.desarrollodroide.data.mapper.toEntityModel
import com.desarrollodroide.data.website.BookmarkThumbnails
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.WebsiteFailure
import com.desarrollodroide.data.website.WebsiteMetadataQueue
import com.desarrollodroide.data.website.websiteDownloadUrl
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.EditedField
import com.desarrollodroide.model.Tag
import com.desarrollodroide.model.serverTimestampNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import com.desarrollodroide.data.backup.portableUrl
import com.desarrollodroide.data.backup.normalizedBookmarkUrl
import com.desarrollodroide.data.local.room.entity.BookmarkWithTags
import java.util.TreeMap
import java.util.UUID

class LocalBookmarkLibrary(
    private val database: BookmarksDatabase,
    private val errorHandler: ErrorHandler,
    private val websiteQueue: WebsiteMetadataQueue? = null,
    private val offlineArticles: OfflineArticles? = null,
    private val preferences: SettingsPreferenceDataSource? = null,
    private val thumbnails: BookmarkThumbnails? = null,
) {
    private val bookmarks = database.bookmarksDao()
    private val tags = database.tagDao()
    private val articles = database.bookmarkHtmlDao()

    private val maintenanceRequests = Mutex()

    val thumbnailBytes = thumbnails?.storedBytes(bookmarks)

    fun countBookmarks(
        tagIds: List<Int>,
        searchText: String,
        showOnlyHiddenTag: Boolean,
        hiddenTagId: Int?,
        continueReading: Boolean = false,
        quickFilter: LibraryQuickFilter = LibraryQuickFilter.NONE,
    ): Flow<Int> = bookmarks.countShown(
        searchText = searchText.trim(),
        tagIds = tagIds.distinct(),
        filterByTags = tagIds.isNotEmpty(),
        onlyHiddenTag = showOnlyHiddenTag,
        hiddenTagId = hiddenTagId,
        continueReading = continueReading,
        quickFilter = quickFilter.ordinal,
    )

    fun getLocalPagingBookmarks(
        tagIds: List<Int>,
        searchText: String,
        showOnlyHiddenTag: Boolean,
        hiddenTagId: Int?,
        continueReading: Boolean = false,
        includeAnnotationCount: Boolean = true,
        quickFilter: LibraryQuickFilter = LibraryQuickFilter.NONE,
        sort: LibrarySort = LibrarySort.NEWEST,
    ): Flow<PagingData<Bookmark>> {
        val query = searchText.trim()
        val ids = tagIds.distinct()
        return Pager(
            config = PagingConfig(pageSize = 30, prefetchDistance = 2, enablePlaceholders = false),
            pagingSourceFactory = {
                when {
                    sort != LibrarySort.NEWEST -> bookmarks.getSortedPagingBookmarks(
                        query, ids, ids.isNotEmpty(), showOnlyHiddenTag, hiddenTagId, includeAnnotationCount,
                        quickFilter = quickFilter.ordinal, sortOrder = sort.ordinal, continueReading = continueReading,
                    )
                    continueReading -> bookmarks.getContinueReadingPagingBookmarks(
                        query, ids, ids.isNotEmpty(), showOnlyHiddenTag, hiddenTagId, includeAnnotationCount,
                        quickFilter = quickFilter.ordinal,
                    )
                    else -> bookmarks.getFilteredPagingBookmarks(
                        query, ids, ids.isNotEmpty(), showOnlyHiddenTag, hiddenTagId, includeAnnotationCount,
                        quickFilter = quickFilter.ordinal,
                    )
                }
            },
        ).flow.map { page -> page.map { it.toDomainModel() } }
    }

    fun observeBookmark(id: Int) = bookmarks.observeBookmarkWithTags(id).map { it?.toDomainModel() }

    suspend fun add(bookmark: Bookmark) {
        val saved = database.withTransaction {
            val url = normalizeUrl(bookmark.url)
            ensureUniqueUrl(url)
            val id = nextStandaloneBookmarkId(bookmarks.maxLocalBookmarkId())
            val stored = bookmark.copy(
                id = id,
                url = url,
                title = if (bookmark.title.isBlank() || bookmark.title == bookmark.url) url else bookmark.title,
            ).toEntityModel().copy(metadataKey = newMetadataKey(url))
            val storedTags = resolveTags(bookmark.tags.map { it.name }).map { it.toEntityModel() }
            bookmarks.insertPageWithTags(listOf(BookmarkWithTags(stored, storedTags)))
            stored
        }
        queueWebsiteWork(saved)
    }

    suspend fun edit(bookmark: Bookmark, editedFields: Set<EditedField>? = null) {
        val pending = database.withTransaction {
            val current = checkNotNull(bookmarks.getBookmarkById(bookmark.id)) {
                "Bookmark no longer exists"
            }
            val url = if (bookmark.url == current.url) current.url else normalizeUrl(bookmark.url)
            val changedUrl = url != current.url
            if (changedUrl) ensureUniqueUrl(url, current.id)
            val key = if (changedUrl) newMetadataKey(url) else current.metadataKey
            val title = if (editedFields == null || EditedField.TITLE in editedFields) bookmark.title else current.title
            val excerpt = if (editedFields == null || EditedField.EXCERPT in editedFields) bookmark.excerpt else current.excerpt
            val saved = bookmark.copy(
                url = url,
                title = if (changedUrl && title == current.url) url else title.ifBlank { url },
                excerpt = excerpt,
                modified = serverTimestampNow(),
                imageURL = if (changedUrl) "" else current.imageURL,
                hasContent = !changedUrl && current.hasContent,
                wordCount = if (changedUrl) 0 else current.wordCount,
                readingProgress = if (changedUrl) 0f else current.readingProgress,
                lastReadAt = if (changedUrl) null else current.lastReadAt,
            ).toEntityModel().copy(
                metadataKey = key,
                articleRequestKey = if (changedUrl) null else current.articleRequestKey,
            )
            if (changedUrl) {
                articles.deleteBookmarkHtml(bookmark.id)
                database.annotationsDao().deleteForBookmark(bookmark.id)
            }
            bookmarks.updateBookmarkWithTags(saved, resolveTags(bookmark.tags.map { it.name }).map { it.id })
            if (changedUrl) current to saved else null
        }
        pending?.let { (previous, saved) ->
            cleanUp(listOf(previous))
            queueWebsiteWork(saved)
        }
    }

    private suspend fun queueWebsiteWork(bookmark: BookmarkEntity) {
        val articleQueued = try {
            if (preferences?.autoDownloadArticlesFlow?.first() == true) {
                offlineArticles?.downloadWhenSaved(bookmark.id, bookmark.url, bookmark.metadataKey) == true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The bookmark is already saved. A background scheduling error should not fail it.
            Log.w("LocalBookmarkLibrary", "Could not queue an offline article", e)
            false
        }
        if (!articleQueued) {
            try {
                bookmark.metadataKey?.let { websiteQueue?.enqueue(bookmark.id, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("LocalBookmarkLibrary", "Could not queue website details", e)
            }
        }
    }

    suspend fun fetchWebsiteDetails(bookmarkId: Int): Flow<WebsiteFailure?>? {
        val queue = websiteQueue ?: return null
        val key = database.withTransaction {
            val current = bookmarks.getBookmarkById(bookmarkId) ?: return@withTransaction null
            val request = newMetadataKey(current.url) ?: return@withTransaction null
            if (bookmarks.setMetadataKey(bookmarkId, current.url, request) == 1) request else null
        } ?: return null
        return queue.outcome(queue.enqueue(bookmarkId, key))
    }

    suspend fun queueSelectedArticles(ids: List<Int>): Int =
        ids.distinct().count { id ->
            val current = bookmarks.getBookmarkById(id) ?: return@count false
            offlineArticles?.queueDownload(id, current.url, missingOnly = false) == true
        }

    suspend fun queueSelectedWebsiteDetails(ids: List<Int>): Int =
        ids.distinct().count { id ->
            val current = bookmarks.getBookmarkById(id) ?: return@count false
            queueMaintenance(current, refresh = true, includeArticle = false)
        }

    private val librarySweep = Mutex()

    internal suspend fun queueLibraryMaintenance(refresh: Boolean) = librarySweep.withLock {
        var afterId = Long.MIN_VALUE
        while (true) {
            val page = bookmarks.maintenancePage(afterId, 100)
            if (page.isEmpty()) return@withLock
            for (row in page) queueMaintenance(row, refresh, includeArticle = true)
            afterId = page.last().id.toLong()
        }
    }

    private suspend fun queueMaintenance(row: BookmarkEntity, refresh: Boolean, includeArticle: Boolean): Boolean =
        maintenanceRequests.withLock {
            val current = bookmarks.getBookmarkById(row.id)?.takeIf { it.url == row.url }
                ?: return@withLock false
            if (websiteDownloadUrl(current.url) == null) return@withLock false
            val needsArticle = includeArticle && (refresh || !current.hasContent)
            val needsDetails = refresh || current.title.isBlank() || current.title == current.url ||
                (thumbnails?.isMissing(current.imageURL) ?: current.imageURL.isBlank())
            val pendingDetails = current.metadataKey?.let { key ->
                websiteQueue?.isPending(key) == true || offlineArticles?.isMetadataPending(current.id, key) == true
            } == true
            val metadataKey = if (needsDetails && !pendingDetails) newMetadataKey(current.url) else null
            withContext(NonCancellable) {
                if (metadataKey != null && bookmarks.setMetadataKey(current.id, current.url, metadataKey) != 1) {
                    return@withContext false
                }
                val articleQueued = needsArticle &&
                    offlineArticles?.queueDownload(current.id, current.url, !refresh, metadataKey) == true
                if (metadataKey != null && !articleQueued) {
                    websiteQueue?.enqueue(current.id, metadataKey, missingOnly = !refresh)
                }
                articleQueued || metadataKey != null || (needsDetails && pendingDetails)
            }
        }

    private fun newMetadataKey(url: String): String? =
        if (websiteQueue != null && websiteDownloadUrl(url) != null) {
            UUID.randomUUID().toString()
        } else null

    private suspend fun ensureUniqueUrl(url: String, exceptId: Int = 0) {
        if (bookmarks.containsUrl(normalizedBookmarkUrl(url), exceptId)) throw DuplicateBookmarkException()
    }

    private fun normalizeUrl(url: String): String = portableUrl(url, allowUserInfo = true) ?: url.trim()

    suspend fun delete(bookmarkId: Int) = delete(listOf(bookmarkId))

    suspend fun delete(ids: List<Int>) {
        if (ids.isEmpty()) return
        val removed = database.withTransaction {
            ids.distinct().chunked(MAX_IDS_PER_STATEMENT).flatMap { batch ->
                val rows = bookmarks.getBookmarksByIds(batch)
                bookmarks.deleteBookmarksByIds(batch)
                rows
            }
        }
        cleanUp(removed)
    }

    private suspend fun cleanUp(rows: List<BookmarkEntity>) = withContext(NonCancellable) {
        rows.forEach { row ->
            row.metadataKey?.let { websiteQueue?.cancel(it) }
            row.articleRequestKey?.let { offlineArticles?.cancelRequest(it) }
        }
        thumbnails?.deleteUnreferenced(bookmarks, rows.map { it.imageURL })
    }

    suspend fun tagBookmarks(ids: List<Int>, names: List<String>) = database.withTransaction {
        val existing = loadTagsByName()
        val modified = serverTimestampNow()
        ids.distinct().chunked(MAX_IDS_PER_STATEMENT).forEach { batch ->
            bookmarks.getBookmarksWithTags(batch).forEach { row ->
                val assigned = resolveTags(row.tags.map { it.name } + names, existing)
                bookmarks.updateBookmarkWithTags(row.bookmark.copy(modified = modified), assigned.map { it.id })
            }
        }
    }

    suspend fun addBookmarkTag(bookmarkId: Int, name: String) = tagBookmarks(listOf(bookmarkId), listOf(name))

    suspend fun removeBookmarkTag(bookmarkId: Int, tagId: Int) = database.withTransaction {
        val row = bookmarks.getBookmarkWithTags(bookmarkId) ?: return@withTransaction
        bookmarks.updateBookmarkWithTags(
            row.bookmark.copy(modified = serverTimestampNow()),
            row.tags.filterNot { it.id == tagId }.map { it.id },
        )
    }

    suspend fun removeTagsFromBookmarks(bookmarkIds: List<Int>, tagIds: Set<Int>) = database.withTransaction {
        bookmarkIds.distinct().chunked(MAX_IDS_PER_STATEMENT).forEach { batch ->
            tagIds.forEach { tagId -> bookmarks.removeBookmarkTagLinks(batch, tagId) }
        }
    }

    fun getLocalTags() = tags.observeTagsWithCounts().map { rows -> rows.map { it.toDomainModel() } }

    fun createTag(name: String) = operation {
        database.withTransaction { resolveTags(listOf(name)).singleOrNull() }
    }

    fun renameTag(tagId: Int, name: String) = operation {
        database.withTransaction {
            val trimmed = name.trim()
            require(trimmed.isNotEmpty())
            val existing = tags.getAllTags().first()
            if (existing.any { it.id != tagId && it.name.equals(trimmed, ignoreCase = true) }) {
                throw DuplicateTagNameException()
            }
            tags.renameTag(tagId, trimmed)
            existing.firstOrNull { it.id == tagId }?.copy(name = trimmed)?.toDomainModel()
        }
    }

    fun deleteTag(tagId: Int) = operation {
        withContext(NonCancellable) {
            tags.deleteTagById(tagId)
            preferences?.removeDeletedTag(tagId)
        }
        Unit
    }

    private suspend fun loadTagsByName(): MutableMap<String, TagEntity> =
        TreeMap<String, TagEntity>(String.CASE_INSENSITIVE_ORDER).apply {
            tags.getAllTags().first().forEach { putIfAbsent(it.name, it) }
        }

    private suspend fun resolveTags(
        names: List<String>,
        existing: MutableMap<String, TagEntity>? = null,
    ): List<Tag> {
        val byName = existing ?: loadTagsByName()
        return names.map(String::trim).filter(String::isNotEmpty).map { name ->
            byName.getOrPut(name) {
                val newTag = TagEntity(id = 0, name = name, nBookmarks = 0)
                newTag.copy(id = Math.toIntExact(tags.insertLocalTag(newTag)))
            }.toDomainModel()
        }.distinctBy { it.id }
    }

    private fun <T> operation(block: suspend () -> T) = flow<Result<T>> {
        val result = try {
            Result.Success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(errorHandler.getError(e))
        }
        emit(result)
    }
}

internal fun nextStandaloneBookmarkId(currentMaximum: Int): Int {
    require(currentMaximum < Int.MAX_VALUE) { "This library has reached its bookmark ID limit." }
    return currentMaximum + 1
}

class DuplicateBookmarkException : IllegalArgumentException("This link is already in your library")

class DuplicateTagNameException : IllegalArgumentException("A tag with this name already exists")


enum class LibraryQuickFilter { NONE, UNREAD, OFFLINE, ANNOTATED, UNTAGGED }
enum class LibrarySort { NEWEST, OLDEST, RECENTLY_READ, SHORTEST }
