package com.desarrollodroide.data.repository

import androidx.room.withTransaction
import com.desarrollodroide.common.result.ErrorHandler
import com.desarrollodroide.common.result.Result
import android.util.Log
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.TagEntity
import com.desarrollodroide.data.mapper.toDomainModel
import com.desarrollodroide.data.mapper.toEntityModel
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.WebsiteMetadataQueue
import com.desarrollodroide.data.website.websiteDownloadUrl
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.EditedField
import com.desarrollodroide.model.Tag
import com.desarrollodroide.model.serverTimestampNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID

class LocalBookmarkLibrary(
    private val database: BookmarksDatabase,
    private val errorHandler: ErrorHandler,
    private val websiteQueue: WebsiteMetadataQueue? = null,
    private val offlineArticles: OfflineArticles? = null,
    private val preferences: SettingsPreferenceDataSource? = null,
) : TagsRepository {
    private val bookmarks = database.bookmarksDao()
    private val tags = database.tagDao()
    private val articles = database.bookmarkHtmlDao()

    suspend fun add(bookmark: Bookmark) {
        val saved = database.withTransaction {
            val url = normalizeUrl(bookmark.url)
            ensureUniqueUrl(url)
            val id = Math.incrementExact(bookmarks.maxBookmarkId())
            val stored = bookmark.copy(
                id = id,
                url = url,
                title = if (bookmark.title.isBlank() || bookmark.title == bookmark.url) url else bookmark.title,
                tags = resolveTags(bookmark.tags.map { it.name }),
            ).toEntityModel().copy(metadataKey = newMetadataKey(url))
            bookmarks.insertPageWithTags(listOf(stored))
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
                tags = resolveTags(bookmark.tags.map { it.name }),
                imageURL = if (changedUrl) "" else current.imageURL,
                hasContent = !changedUrl && current.hasContent,
            ).toEntityModel().copy(
                metadataKey = key,
                articleRequestKey = if (changedUrl) null else current.articleRequestKey,
            )
            if (changedUrl) articles.deleteBookmarkHtml(bookmark.id)
            bookmarks.updateBookmarkWithTags(saved)
            saved.takeIf { changedUrl }
        }
        pending?.let { queueWebsiteWork(it) }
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

    suspend fun fetchWebsiteDetails(bookmarkId: Int): Flow<Boolean>? {
        val queue = websiteQueue ?: return null
        val key = database.withTransaction {
            val current = bookmarks.getBookmarkById(bookmarkId) ?: return@withTransaction null
            val request = newMetadataKey(current.url) ?: return@withTransaction null
            if (bookmarks.setMetadataKey(bookmarkId, current.url, request) == 1) request else null
        } ?: return null
        return queue.outcome(queue.enqueue(bookmarkId, key))
    }

    private fun newMetadataKey(url: String): String? =
        if (websiteQueue != null && websiteDownloadUrl(url) != null) {
            UUID.randomUUID().toString()
        } else null

    private suspend fun ensureUniqueUrl(url: String, exceptId: Int = 0) {
        if (bookmarks.containsUrl(url.substringBefore('#'), exceptId)) throw DuplicateBookmarkException()
    }

    private fun normalizeUrl(url: String): String = url.toHttpUrlOrNull()?.toString() ?: url.trim()

    suspend fun delete(bookmarkId: Int) {
        database.withTransaction {
            articles.deleteBookmarkHtml(bookmarkId)
            bookmarks.deleteBookmarkTagCrossRefs(bookmarkId)
            bookmarks.deleteBookmarkById(bookmarkId)
        }
    }

    suspend fun tagBookmarks(ids: List<Int>, names: List<String>) = database.withTransaction {
        ids.mapNotNull { bookmarks.getBookmarkById(it) }.forEach { bookmark ->
            val assigned = resolveTags(bookmark.tags.map { it.name } + names)
            bookmarks.updateBookmarkWithTags(bookmark.copy(tags = assigned, modified = serverTimestampNow()))
        }
    }

    override fun getLocalTags() = tags.observeTagsWithCounts().map { rows -> rows.map { it.toDomainModel() } }

    override fun getTags(token: String, serverUrl: String) = operation { getLocalTags().first() }

    override fun createTag(token: String, serverUrl: String, name: String) = operation {
        database.withTransaction { resolveTags(listOf(name)).singleOrNull() }
    }

    override fun renameTag(token: String, serverUrl: String, tagId: Int, name: String) = operation {
        database.withTransaction {
            val trimmed = name.trim()
            require(trimmed.isNotEmpty())
            val existing = tags.getAllTags().first()
            require(existing.none { it.id != tagId && it.name.equals(trimmed, ignoreCase = true) }) {
                "A tag with this name already exists"
            }
            tags.renameTag(tagId, trimmed)
            existing.firstOrNull { it.id == tagId }?.copy(name = trimmed)?.toDomainModel()
        }
    }

    override fun deleteTag(token: String, serverUrl: String, tagId: Int) = operation {
        tags.deleteTagById(tagId)
    }

    private suspend fun resolveTags(names: List<String>): List<Tag> {
        val existing = tags.getAllTags().first().toMutableList()
        return names.map(String::trim).filter(String::isNotEmpty).map { name ->
            val row = existing.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: TagEntity(id = 0, name = name, nBookmarks = 0).let { newTag ->
                    newTag.copy(id = Math.toIntExact(tags.insertLocalTag(newTag))).also(existing::add)
                }
            row.toDomainModel()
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

class DuplicateBookmarkException : IllegalArgumentException("This link is already in your library")
