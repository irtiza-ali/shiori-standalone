package com.desarrollodroide.data.local.room

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ApplicationProvider
import com.desarrollodroide.data.local.room.dao.BookmarkHtmlDao
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Test
class BookmarkHtmlDaoTest {
    @Test
    fun insertsUpdatesAndClearsSavedArticles() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, BookmarksDatabase::class.java,
        ).build()
        try {
            val bookmark = BookmarkEntity(
                id = 1, url = "https://example.com", title = "Saved", excerpt = "",
                author = "", createdAt = "", modified = "", imageURL = "", hasContent = true,
            )
            database.bookmarksDao().insertAll(listOf(bookmark))
            val dao = database.bookmarkHtmlDao()
            val article = BookmarkHtmlEntity(bookmark.id, bookmark.url, "<p>Original</p>")
            dao.insertOrUpdate(article)
            Assert.assertEquals(article, dao.getBookmarkHtml(bookmark.id))
            val updated = article.copy(readableContentHtml = "<p>Updated</p>")
            dao.insertOrUpdate(updated)
            Assert.assertEquals(updated, dao.getBookmarkHtml(bookmark.id))
            dao.deleteAll()
            Assert.assertNull(dao.getBookmarkHtml(bookmark.id))
        } finally {
            database.close()
        }
    }
}
