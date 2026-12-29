package com.desarrollodroide.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.mapper.toDomainModel
import com.desarrollodroide.data.website.BookmarkThumbnails
import com.desarrollodroide.data.website.storeArticle
import java.io.File
import java.net.URI
import java.util.Base64
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalBookmarkLibraryTest {
    @Test
    fun annotationsCanBeEditedAndAreRemovedOnUrlChangeOrBookmarkDeletion() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val library = LocalBookmarkLibrary(db, ErrorHandlerImpl())
            val repo = BookmarkAnnotations(db)
            val url = "https://example.com/annotated"
            val html = "<p>Passage</p>"
            library.add(Bookmark(url = url, title = "Article"))
            val row = db.bookmarksDao().getAll().first().single()
            db.bookmarksDao().setArticleRequest(row.id, url, "saved")
            storeArticle(db, row.id, "saved", url, html)
            val id = repo.create(BookmarkAnnotation(
                bookmarkId = row.id, startOffset = 0, endOffset = 7, quote = "Passage",
                color = HighlightColor.YELLOW,
            ), url, html)
            val note = repo.create(BookmarkAnnotation(bookmarkId = row.id, note = "Standalone"), url, html)
            assertEquals(2, repo.observeCount(row.id).first())
            repo.update(id, row.id, note = "Attached")
            repo.update(id, row.id, changeColor = HighlightColor.BLUE)
            val saved = repo.observe(row.id).first()
            assertEquals(listOf(note, id), saved.map { it.id })
            assertEquals("Attached", saved.last().note)
            assertEquals(HighlightColor.BLUE, saved.last().color)
            repo.delete(id, row.id)
            assertEquals(1, repo.observeCount(row.id).first())

            library.edit(row.toDomainModel().copy(url = "https://example.com/replacement"))
            assertEquals(0, repo.observeCount(row.id).first())
            val replacement = "https://example.com/replacement"
            db.bookmarksDao().setArticleRequest(row.id, replacement, "replacement")
            storeArticle(db, row.id, "replacement", replacement, html)
            repo.create(BookmarkAnnotation(bookmarkId = row.id, note = "Replacement"), replacement, html)
            library.delete(row.id)
            assertEquals(0, repo.observeCount(row.id).first())
        } finally {
            db.close()
        }
    }

    @Test
    fun migratesOldThumbnailsAndRemovesThemAfterEditOrDeletion() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cache = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "thumbnail-cache").toFile()
        val files = java.nio.file.Files.createTempDirectory(context.filesDir.toPath(), "thumbnail-files").toFile()
        val images = BookmarkThumbnails(files, cache)
        val db = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jC6sAAAAASUVORK5CYII=",
            )
            val legacy = File(cache, "website-old.img").apply { writeBytes(png) }
            val library = LocalBookmarkLibrary(db, ErrorHandlerImpl(), thumbnails = images)
            val bookmarks = db.bookmarksDao()
            val bookmark = Bookmark.mock().copy(
                url = "https://example.com/older", imageURL = legacy.toURI().toString(), tags = emptyList(),
            )
            library.add(bookmark)
            images.migrateLegacyImages(bookmarks)
            cache.deleteRecursively()
            val migrated = bookmarks.getAll().first().single()
            val newImage = File(URI(migrated.imageURL))
            assertEquals(files.canonicalFile, newImage.canonicalFile.parentFile)
            assertTrue(png.contentEquals(newImage.readBytes()))
            library.edit(migrated.toDomainModel().copy(url = "https://example.com/edited"))
            assertTrue(!newImage.exists())
            val stored = images.write(png)
            library.add(bookmark.copy(url = "https://example.com/with-photo", imageURL = stored))
            val saved = bookmarks.getAll().first().single { it.imageURL == stored }
            library.delete(saved.id)
            assertTrue(!File(URI(stored)).exists())
        } finally {
            db.close()
            cache.deleteRecursively()
            files.deleteRecursively()
        }
    }

    @Test
    fun matchesLiteralSearchCharactersAndDeduplicatesFtpHosts() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val library = LocalBookmarkLibrary(db, ErrorHandlerImpl())
            val bookmark = Bookmark.mock().copy(url = "FTP://EXAMPLE.COM:21/a#one", title = "50%_off", tags = emptyList())
            library.add(bookmark)
            library.add(bookmark.copy(url = "https://example.com/plain", title = "Sales"))
            val dao = db.bookmarksDao()
            assertEquals(1, dao.countShown("%", emptyList(), false, false, null).first())
            assertEquals(1, dao.countShown("_", emptyList(), false, false, null).first())
            val failure = runCatching { library.add(bookmark.copy(url = "ftp://example.com/a#two")) }
            assertTrue(failure.exceptionOrNull() is DuplicateBookmarkException)
        } finally {
            db.close()
        }
    }

    @Test
    fun savedArticleSurvivesReopeningAndIsInvalidatedWhenTheUrlChanges() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File.createTempFile("offline-article-", ".db", context.cacheDir)
        val libraryUrl = "https://example.com/article"
        val article = "<p>A locally saved article.</p>"
        val id = try {
            val db = Room.databaseBuilder(context, BookmarksDatabase::class.java, file.absolutePath).build()
            try {
                LocalBookmarkLibrary(db, ErrorHandlerImpl()).add(
                    Bookmark.mock().copy(url = libraryUrl, hasContent = false, tags = emptyList()),
                )
                val row = db.bookmarksDao().getAll().first().single()
                db.bookmarksDao().setArticleRequest(row.id, row.url, "first")
                storeArticle(db, row.id, "first", libraryUrl, article)
                db.bookmarksDao().updateReadingPosition(row.id, row.url, 0.4f, 50L)
                row.id
            } finally {
                db.close()
            }
        } catch (e: Exception) {
            android.database.sqlite.SQLiteDatabase.deleteDatabase(file)
            throw e
        }
        val reopened = Room.databaseBuilder(context, BookmarksDatabase::class.java, file.absolutePath).build()
        try {
            val bookmarks = reopened.bookmarksDao()
            val html = reopened.bookmarkHtmlDao()
            val row = checkNotNull(bookmarks.getBookmarkById(id))
            assertTrue(row.hasContent)
            assertEquals(4, row.wordCount)
            assertEquals(0.4f, row.readingProgress, 0f)
            assertEquals(50L, row.lastReadAt)
            assertEquals(article, html.getBookmarkHtml(id)?.readableContentHtml)
            val library = LocalBookmarkLibrary(reopened, ErrorHandlerImpl())
            library.addBookmarkTag(id, "Reading")
            val tagged = checkNotNull(bookmarks.getBookmarkWithTags(id))
            assertEquals(listOf("Reading"), tagged.tags.map { it.name })
            assertEquals(row, tagged.bookmark.copy(modified = row.modified))
            library.removeBookmarkTag(id, tagged.tags.single().id)
            assertTrue(bookmarks.getBookmarkWithTags(id)?.tags.orEmpty().isEmpty())
            library.edit(row.toDomainModel().copy(url = "https://example.com/other"))
            storeArticle(reopened, id, "first", libraryUrl, article)
            assertNull(html.getBookmarkHtml(id))
            val current = checkNotNull(bookmarks.getBookmarkById(id))
            assertEquals(false, current.hasContent)
            assertEquals(0, current.wordCount)
            assertEquals(0f, current.readingProgress, 0f)
            assertNull(current.lastReadAt)
            bookmarks.setArticleRequest(id, current.url, "second")
            storeArticle(reopened, id, "second", current.url, article)
            library.delete(id)
            assertNull(html.getBookmarkHtml(id))
        } finally {
            reopened.close()
            android.database.sqlite.SQLiteDatabase.deleteDatabase(file)
        }
    }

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
    fun bulkTagAndDeleteKeepUnselectedBookmarksAndRemoveSavedArticles() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val library = LocalBookmarkLibrary(db, ErrorHandlerImpl())
            val bookmarks = db.bookmarksDao()
            for (index in 1..3) {
                library.add(Bookmark.mock().copy(url = "https://example.com/$index", tags = emptyList()))
            }
            val ids = bookmarks.getAll().first().map { it.id }.sorted()
            val selected = ids.take(2)
            library.tagBookmarks(selected, listOf("Reading", "reading"))
            val tag = library.getLocalTags().first().single()
            assertEquals(2, tag.nBookmarks)
            for (id in selected) {
                val url = requireNotNull(bookmarks.getBookmarkById(id)).url
                bookmarks.setArticleRequest(id, url, "request-$id")
                storeArticle(db, id, "request-$id", url, "<p>Saved article</p>")
            }

            library.delete(selected + selected.first())
            assertEquals(ids.drop(2), bookmarks.getAll().first().map { it.id })
            assertEquals(0, db.tagDao().countBookmarksWithTag(tag.id))
            selected.forEach { assertNull(db.bookmarkHtmlDao().getBookmarkHtml(it)) }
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
            assertEquals(tag.id, bookmarks.getBookmarkWithTags(first.id)?.tags?.single()?.id)
            assertEquals(tag.id, bookmarks.getBookmarkWithTags(second.id)?.tags?.single()?.id)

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
