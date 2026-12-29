package com.desarrollodroide.data.local.room

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity
import com.desarrollodroide.data.local.room.entity.BookmarkWithTags
import com.desarrollodroide.data.local.room.entity.TagEntity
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
            assertPage(emptyList(), true, listOf(2))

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

    private fun bookmark(id: Int) = BookmarkEntity(
        id = id, url = "https://example.com/story/$id", title = "Story $id", excerpt = "",
        author = "", createdAt = "", modified = "", imageURL = "", hasContent = false,
    )
}
