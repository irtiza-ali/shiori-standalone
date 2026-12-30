package com.desarrollodroide.data.local.room

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity
import com.desarrollodroide.data.local.room.entity.BookmarkWithTags
import com.desarrollodroide.data.local.room.entity.TagEntity
import com.desarrollodroide.data.local.room.entity.toEntity
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookmarksDaoTest {
    @Test
    fun pagingCountAndTagsShareTheSameLibraryFilter() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, BookmarksDatabase::class.java,
        ).build()
        try {
            val dao = db.bookmarksDao()
            val reading = TagEntity(1, "Reading", 0)
            val hidden = TagEntity(2, "Hidden", 0)
            db.tagDao().insertAllTags(listOf(reading, hidden))
            dao.insertPageWithTags(listOf(
                BookmarkWithTags(bookmark(1), listOf(reading)),
                BookmarkWithTags(bookmark(2), listOf(reading, hidden)),
                BookmarkWithTags(bookmark(3), emptyList()),
            ))

            suspend fun assertPage(tagIds: List<Int>, onlyHidden: Boolean, expected: List<Int>) {
                val filterByTags = tagIds.isNotEmpty()
                assertEquals(expected.size, dao.countShown("story", tagIds, filterByTags, onlyHidden, hidden.id).first())
                val page = dao.getFilteredPagingBookmarks("story", tagIds, filterByTags, onlyHidden, hidden.id)
                    .load(PagingSource.LoadParams.Refresh(null, 30, false)) as PagingSource.LoadResult.Page
                assertEquals(expected, page.data.map { it.bookmark.id })
            }
            assertPage(emptyList(), false, listOf(3, 1))
            assertPage(listOf(reading.id), false, listOf(1))
            assertPage(listOf(hidden.id), false, emptyList())
            assertPage(listOf(reading.id, hidden.id), false, emptyList())
            assertPage(listOf(reading.id), true, listOf(2))

            val article = BookmarkHtmlEntity(1, bookmark(1).url, "<p>Saved article</p>")
            db.bookmarkHtmlDao().insertOrUpdate(article)
            dao.insertPageWithTags(listOf(BookmarkWithTags(bookmark(1).copy(title = "Updated"), listOf(reading))))
            assertEquals(article, db.bookmarkHtmlDao().getBookmarkHtml(1))
            dao.deleteBookmarkById(1)
            assertNull(db.bookmarkHtmlDao().getBookmarkHtml(1))
            assertEquals(1, db.tagDao().countBookmarksWithTag(reading.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun pagingShowsSeparateNoteAndHighlightCounts() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, BookmarksDatabase::class.java,
        ).build()
        try {
            val dao = db.bookmarksDao()
            dao.insertAll(listOf(bookmark(1), bookmark(2)))
            val annotations = db.annotationsDao()
            annotations.insert(BookmarkAnnotation(bookmarkId = 1, note = "First").toEntity())
            val highlight = BookmarkAnnotation(
                bookmarkId = 1, startOffset = 0, endOffset = 5, quote = "Quote",
                color = HighlightColor.YELLOW, note = "Attached note",
            )
            val highlightId = annotations.insert(highlight.toEntity())
            annotations.insert(highlight.copy(note = null).toEntity())

            suspend fun counts(): Map<Int, Pair<Int, Int>> {
                val page = dao.getFilteredPagingBookmarks("", emptyList(), false, false, null)
                    .load(PagingSource.LoadParams.Refresh(null, 30, false)) as PagingSource.LoadResult.Page
                return page.data.associate { it.bookmark.id to (it.noteCount to it.highlightCount) }
            }

            assertEquals(mapOf(2 to (0 to 0), 1 to (2 to 2)), counts())
            annotations.delete(highlightId, 1)
            assertEquals(mapOf(2 to (0 to 0), 1 to (1 to 1)), counts())
        } finally {
            db.close()
        }
    }

    @Test
    fun readingPositionIsStoredWithoutChangingBookmarkDetailsAndSortsByRecency() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, BookmarksDatabase::class.java,
        ).build()
        try {
            val dao = db.bookmarksDao()
            val article = bookmark(1).copy(
                hasContent = true, wordCount = 50, metadataKey = "meta", articleRequestKey = "request",
            )
            dao.insertAll(listOf(
                article,
                bookmark(2).copy(hasContent = true, wordCount = 40),
                bookmark(3).copy(hasContent = true, wordCount = 90, readingProgress = 1f),
                bookmark(4).copy(hasContent = true, wordCount = 20, readingProgress = 0.001f),
                bookmark(5).copy(readingProgress = 0.8f),
            ))
            assertEquals(1, dao.updateReadingPosition(1, article.url, 0.25f, 20L))
            assertEquals(1, dao.updateReadingPosition(2, bookmark(2).url, 0.5f, 10L))
            assertEquals(0, dao.updateReadingPosition(1, "https://example.com/old", 0.8f, 30L))
            assertEquals(article.copy(readingProgress = 0.25f, lastReadAt = 20L), dao.getBookmarkById(1))
            assertEquals(2, dao.countShown("", emptyList(), false, false, null, continueReading = true).first())
            val page = dao.getContinueReadingPagingBookmarks("", emptyList(), false, false, null)
                .load(PagingSource.LoadParams.Refresh(null, 30, false)) as PagingSource.LoadResult.Page
            assertEquals(listOf(1, 2), page.data.map { it.bookmark.id })
            dao.clearArticle(1)
            assertEquals(article.copy(hasContent = false, wordCount = 0, articleRequestKey = null), dao.getBookmarkById(1))
            assertEquals(0, dao.updateReadingPosition(1, article.url, 0.9f, 30L))
        } finally {
            db.close()
        }
    }

    @Test
    fun removingSelectedTagsPreservesOtherTagsAndBookmarkData() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, BookmarksDatabase::class.java,
        ).build()
        try {
            val dao = db.bookmarksDao()
            val reading = TagEntity(1, "Reading", 0)
            val science = TagEntity(2, "Science", 0)
            val article = bookmark(1).copy(hasContent = true, wordCount = 100, readingProgress = 0.5f)
            db.tagDao().insertAllTags(listOf(reading, science))
            dao.insertPageWithTags(listOf(
                BookmarkWithTags(article, listOf(reading, science)),
                BookmarkWithTags(bookmark(2), listOf(reading)),
            ))
            dao.removeBookmarkTagLinks(listOf(1), reading.id)
            assertEquals(article, dao.getBookmarkById(1))
            assertEquals(listOf(science.id), dao.getBookmarkWithTags(1)?.tags?.map { it.id })
            assertEquals(listOf(reading.id), dao.getBookmarkWithTags(2)?.tags?.map { it.id })
        } finally {
            db.close()
        }
    }

    private fun bookmark(id: Int) = BookmarkEntity(
        id = id, url = "https://example.com/story/$id", title = "Story $id", excerpt = "",
        author = "", createdAt = "", modified = "", imageURL = "", hasContent = false,
    )
}
