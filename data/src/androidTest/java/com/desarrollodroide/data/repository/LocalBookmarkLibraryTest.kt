package com.desarrollodroide.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.mapper.toDomainModel
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalBookmarkLibraryTest {
    @Test
    fun metadataFillsOnlyMissingFieldsAndCannotWriteAfterTheRequestChanges() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val library = LocalBookmarkLibrary(db, ErrorHandlerImpl())
            val bookmarks = db.bookmarksDao()
            val link = Bookmark.mock().copy(
                url = "https://example.com/page#intro",
                title = "My title",
                excerpt = "",
                tags = emptyList(),
            )
            library.add(link)
            val row = bookmarks.getAll().first().single()
            val duplicate = runCatching { library.add(link.copy(url = "https://example.com/page#details")) }
            assertTrue(duplicate.exceptionOrNull() is DuplicateBookmarkException)

            bookmarks.setMetadataKey(row.id, row.url, "current")
            assertEquals(0, bookmarks.applyWebsiteMetadata(row.id, "old", "Stale", "Stale", null))
            assertEquals(1, bookmarks.applyWebsiteMetadata(row.id, "current", "Website title", "Description", null))
            val saved = checkNotNull(bookmarks.getBookmarkById(row.id))
            assertEquals("My title", saved.title)
            assertEquals("Description", saved.excerpt)
            library.delete(row.id)
            assertEquals(0, bookmarks.applyWebsiteMetadata(row.id, "current", null, "Stale", null))
        } finally {
            db.close()
        }
    }

    @Test
    fun concurrentSavesShareCanonicalTagsAndKeepIndependentBookmarks() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val library = LocalBookmarkLibrary(db, ErrorHandlerImpl())
            val bookmarks = db.bookmarksDao()
            val one = Bookmark.mock().copy(
                url = "https://example.com/one",
                title = "",
                tags = listOf(Tag(id = -1, name = "Reading")),
            )
            val two = one.copy(url = "https://example.com/two", tags = listOf(Tag(id = -1, name = "reading")))

            awaitAll(async { library.add(one) }, async { library.add(two) })

            val rows = bookmarks.getAll().first().associateBy { it.url }
            val first = rows.getValue(one.url)
            val second = rows.getValue(two.url)
            assertNotEquals(first.id, second.id)
            assertEquals(one.url, first.title)
            val tag = library.getLocalTags().first().single()
            assertEquals(2, tag.nBookmarks)
            assertEquals(tag.id, first.tags.single().id)
            assertEquals(tag.id, second.tags.single().id)

            library.edit(first.toDomainModel().copy(title = "Updated", tags = emptyList()))
            assertEquals("Updated", bookmarks.getBookmarkById(first.id)?.title)
            assertEquals(1, library.getLocalTags().first().single().nBookmarks)

            library.delete(second.id)
            assertEquals(0, library.getLocalTags().first().single().nBookmarks)
            assertEquals(0, db.tagDao().countBookmarksWithTag(tag.id))
            assertEquals(listOf(first.id), bookmarks.getAll().first().map { it.id })
        } finally {
            db.close()
        }
    }
}
