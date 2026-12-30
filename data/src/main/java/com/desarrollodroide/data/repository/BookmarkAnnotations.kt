package com.desarrollodroide.data.repository

import androidx.room.withTransaction
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.toEntity
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.model.serverTimestampNow
import kotlinx.coroutines.flow.map

class BookmarkAnnotations(private val database: BookmarksDatabase) {
    private val annotations = database.annotationsDao()

    fun observe(bookmarkId: Int) = annotations.observe(bookmarkId).map { rows -> rows.map { it.toDomain() } }

    fun observeCount(bookmarkId: Int) = annotations.observeCount(bookmarkId)

    suspend fun create(annotation: BookmarkAnnotation, url: String, expectedHtml: String?): Long =
        database.withTransaction {
            val bookmark = database.bookmarksDao().getBookmarkById(annotation.bookmarkId)
            check(bookmark?.url == url) { "The bookmark changed" }
            if (annotation.isHighlight) {
                val article = database.bookmarkHtmlDao().getBookmarkHtml(annotation.bookmarkId)
                check(article?.url == url && article.readableContentHtml == expectedHtml) {
                    "The offline article changed"
                }
            }
            annotations.insert(annotation.copy(id = 0).toEntity())
        }

    suspend fun update(id: Long, bookmarkId: Int, changeColor: HighlightColor? = null, note: String? = null) =
        database.withTransaction {
            val current = annotations.get(id, bookmarkId)?.toDomain() ?: return@withTransaction
            val updated = current.copy(
                color = changeColor ?: current.color,
                note = if (changeColor != null) current.note else note?.trim()?.takeIf(String::isNotEmpty),
                updatedAt = serverTimestampNow(),
            )
            annotations.update(id, bookmarkId, updated.color?.name, updated.note, updated.updatedAt)
        }

    suspend fun delete(id: Long, bookmarkId: Int) = annotations.delete(id, bookmarkId)
}
