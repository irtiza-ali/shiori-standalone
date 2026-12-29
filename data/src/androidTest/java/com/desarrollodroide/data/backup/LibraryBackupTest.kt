package com.desarrollodroide.data.backup

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.data.local.preferences.SettingsPreferencesDataSourceImpl
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import com.desarrollodroide.data.mapper.toDomainModel
import com.desarrollodroide.data.repository.ErrorHandlerImpl
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.website.BookmarkThumbnails
import com.desarrollodroide.data.website.storeArticle
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.data.local.preferences.ReaderBackground
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.model.Tag
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryBackupTest {
    @Test
    fun annotationRestoreMergesIdempotentlyAndFullZipReplaces() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "annotation-backup-${UUID.randomUUID()}").apply { mkdir() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val target = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val backup = LibraryBackup(target, preferences(folder, scope), folder, BookmarkThumbnails(folder, folder))
            val url = "https://example.com/notes"
            val annotations = listOf(
                BookmarkAnnotation(
                    bookmarkId = 0, startOffset = 0, endOffset = 5, quote = "Saved",
                    color = HighlightColor.GREEN, note = "Attached",
                ),
                BookmarkAnnotation(bookmarkId = 0, note = "Standalone"),
            )
            val record = PortableBookmark(url, article = "<p>Saved article</p>", annotations = annotations)
            val source = PortableLibrary(listOf(record, record.copy(url = "$url#duplicate", article = null)))
            fun encoded(format: BookmarkFileFormat) =
                ByteArrayOutputStream().apply { BookmarkFiles.write(this, format, source) }.toByteArray()
            val json = backup.prepare { encoded(BookmarkFileFormat.JSON).inputStream() }
            backup.restore(json, replace = false)
            backup.restore(json, replace = false)
            assertEquals(2, target.annotationsDao().getAll().size)
            val zip = backup.prepare { encoded(BookmarkFileFormat.ZIP).inputStream() }
            backup.restore(zip, replace = true)
            val exported = ByteArrayOutputStream()
            backup.export(BookmarkFileFormat.ZIP) { exported }
            val roundTrip = backup.prepare { exported.toByteArray().inputStream() }.library.bookmarks.single()
            assertEquals(annotations, roundTrip.annotations)
            assertEquals("<p>Saved article</p>", roundTrip.article)
        } finally {
            target.close()
            scope.cancel()
            folder.deleteRecursively()
        }
    }

    @Test
    fun largeLibraryRestoresAndRemainsSearchableByTag() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "large-backup-test-${UUID.randomUUID()}").apply { mkdir() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val target = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val backup = LibraryBackup(target, preferences(folder, scope), folder, BookmarkThumbnails(folder, folder))
            for (size in listOf(100, 1_000, 5_000)) {
                val records = (1..size).map { index ->
                    PortableBookmark(
                        url = "https://example.com/bookmark/$index",
                        title = "Bookmark $index",
                        tags = listOf(if (index % 2 == 0) "Even" else "Odd"),
                        article = "<p>Offline article $index</p>".takeIf { index % 20 == 0 },
                    )
                }
                val output = ByteArrayOutputStream()
                BookmarkFiles.write(output, BookmarkFileFormat.ZIP, PortableLibrary(records))
                val archive = output.toByteArray()
                val prepared = backup.prepare { archive.inputStream() }
                assertEquals(size, backup.restore(prepared, replace = true).added)
                val tag = target.tagDao().getAllTags().first().single { it.name == "Even" }
                val bookmarks = target.bookmarksDao()
                assertEquals(size / 2, bookmarks.countShown("", listOf(tag.id), true, false, null).first())
                assertEquals(1, bookmarks.countShown("Bookmark $size", listOf(tag.id), true, false, null).first())
                assertEquals(size, backup.restore(prepared, replace = false).merged)
                val rows = bookmarks.getAll().first()
                assertEquals(size, rows.size)
                val last = rows.single { it.url.endsWith("/$size") }
                assertEquals("<p>Offline article $size</p>",
                    target.bookmarkHtmlDao().getBookmarkHtml(last.id)?.readableContentHtml)
                val exported = ByteArrayOutputStream()
                assertEquals(size, backup.export(BookmarkFileFormat.ZIP) { exported })
                val reimported = backup.prepare { exported.toByteArray().inputStream() }
                assertEquals(size, reimported.bookmarks)
                assertEquals(size / 20, reimported.library.bookmarks.count { it.article != null })
            }
        } finally {
            target.close()
            scope.cancel()
            folder.deleteRecursively()
        }
    }

    @Test
    fun fullBackupMergesByUrlAndCanReplaceTheLibraryAndPortableSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "backup-test-${UUID.randomUUID()}").apply { mkdir() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val source = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, BookmarksDatabase::class.java).build()
        try {
            val sourceFolder = File(folder, "source").apply { mkdir() }
            val targetFolder = File(folder, "target").apply { mkdir() }
            val sourcePreferences = preferences(sourceFolder, scope)
            val targetPreferences = preferences(targetFolder, scope)
            val writer = LibraryBackup(source, sourcePreferences, sourceFolder, BookmarkThumbnails(sourceFolder, sourceFolder))
            val reader = LibraryBackup(target, targetPreferences, targetFolder, BookmarkThumbnails(targetFolder, targetFolder))
            val url = "https://example.com/article"
            val imageData = Base64.getDecoder().decode(PNG)
            val article = """<p>Text saved offline.</p><img src="data:image/png;base64,$PNG">"""
            val image = File(sourceFolder, "website-test.img").apply { writeBytes(imageData) }
            val bookmark = Bookmark.mock().copy(
                url = "$url#source", title = "Source title", tags = listOf(Tag(-1, "Reading")),
                hasContent = false, imageURL = image.toURI().toString(),
            )
            val sourceLibrary = LocalBookmarkLibrary(source, ErrorHandlerImpl())
            sourceLibrary.add(bookmark)
            val record = source.bookmarksDao().getAll().first().single()
            source.bookmarksDao().setArticleRequest(record.id, record.url, "request")
            storeArticle(source, record.id, "request", record.url, article)
            val hidden = source.tagDao().getAllTags().first().single().toDomainModel()
            sourceLibrary.createTag("Unused").first()
            sourcePreferences.setHideTag(hidden)
            sourcePreferences.setCompactView(true)
            sourcePreferences.setAutoDownloadArticles(false)
            sourcePreferences.setTheme(ThemeMode.DARK)
            sourcePreferences.updateReaderStyle { it.copy(background = ReaderBackground.SEPIA, showImages = false) }
            sourcePreferences.setLastHighlightColor(HighlightColor.PINK)

            val output = ByteArrayOutputStream()
            assertEquals(1, writer.export(BookmarkFileFormat.ZIP) { output })
            val plan = reader.prepare { output.toByteArray().inputStream() }
            assertTrue(plan.canReplace)
            val targetLibrary = LocalBookmarkLibrary(target, ErrorHandlerImpl())
            val deletedThumbnail = File(targetFolder, "website-already-evicted.img")
            targetLibrary.add(bookmark.copy(
                url = "$url#other", title = "Keep this title", tags = listOf(Tag(-1, "Local")),
                imageURL = deletedThumbnail.toURI().toString(), hasContent = true,
            ))
            targetLibrary.add(bookmark.copy(url = "https://example.org/", title = "Keep this bookmark", tags = emptyList(), imageURL = ""))
            assertEquals(BookmarkImportResult(0, 1, 0), reader.restore(plan, replace = false))
            assertEquals(BookmarkImportResult(0, 1, 0), reader.restore(plan, replace = false))
            val merged = target.bookmarksDao().getAll().first().single { it.url.startsWith(url) }
            assertEquals("Keep this title", merged.title)
            assertEquals(3, merged.wordCount)
            assertEquals(setOf("Local", "Reading"), target.bookmarksDao().getBookmarkWithTags(merged.id)!!.tags.map { it.name }.toSet())
            assertEquals(2, target.bookmarksDao().getAll().first().size)
            assertTrue(target.bookmarkHtmlDao().getBookmarkHtml(merged.id)?.readableContentHtml.orEmpty().contains(PNG))
            val previousThumbnail = File(URI(merged.imageURL))
            assertArrayEquals(imageData, previousThumbnail.readBytes())

            assertEquals(BookmarkImportResult(1, 0, 0), reader.restore(plan, replace = true))
            val restored = target.bookmarksDao().getAll().first().single()
            assertEquals("Source title", restored.title)
            assertEquals(3, restored.wordCount)
            assertTrue("The replaced thumbnail should be removed", !previousThumbnail.exists())
            assertArrayEquals(imageData, File(URI(restored.imageURL)).readBytes())
            assertEquals(setOf("Reading", "Unused"), target.tagDao().getAllTags().first().map { it.name }.toSet())
            assertEquals(target.bookmarksDao().getBookmarkWithTags(restored.id)!!.tags.single().id, targetPreferences.hideTagFlow.first()?.id)
            assertTrue(targetPreferences.compactViewFlow.first())
            assertEquals(false, targetPreferences.autoDownloadArticlesFlow.first())
            assertEquals(ThemeMode.DARK, targetPreferences.getThemeMode())
            assertEquals(ReaderBackground.SEPIA, targetPreferences.readerStyleFlow.first().background)
            assertEquals(false, targetPreferences.readerStyleFlow.first().showImages)
            assertEquals(HighlightColor.PINK, targetPreferences.lastHighlightColor.first())
        } finally {
            source.close()
            target.close()
            scope.cancel()
            folder.deleteRecursively()
        }
    }

    @Test
    fun aFailedReplacementRollsBackBookmarksTagsAndArticles() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "backup-rollback-${UUID.randomUUID()}").apply { mkdir() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val path = File(folder, "library.db").absolutePath
        fun open() = Room.databaseBuilder(context, BookmarksDatabase::class.java, path).build()
        try {
            val db = open()
            try {
                val library = LocalBookmarkLibrary(db, ErrorHandlerImpl())
                library.add(Bookmark.mock().copy(
                    url = "https://example.com/keep", title = "Keep", tags = listOf(Tag(-1, "Reading")),
                    hasContent = false, imageURL = "",
                ))
                val row = db.bookmarksDao().getAll().first().single()
                db.bookmarksDao().setArticleRequest(row.id, row.url, "saved")
                storeArticle(db, row.id, "saved", row.url, "<p>Existing offline article</p>")
                db.openHelper.writableDatabase.execSQL("""
                    CREATE TRIGGER reject_second_import BEFORE INSERT ON bookmarks
                    WHEN NEW.title = 'Reject import'
                    BEGIN SELECT RAISE(ABORT, 'Simulated write failure'); END
                """.trimIndent())
                val bytes = ByteArrayOutputStream().apply {
                    BookmarkFiles.write(this, BookmarkFileFormat.ZIP, PortableLibrary(listOf(
                        PortableBookmark(
                            url = "https://example.com/first", title = "First", tags = listOf("New"),
                            image = Base64.getDecoder().decode(PNG),
                        ),
                        PortableBookmark(url = "https://example.com/reject", title = "Reject import"),
                    )))
                }.toByteArray()
                val backup = LibraryBackup(db, preferences(folder, scope), folder, BookmarkThumbnails(folder, folder))
                val prepared = backup.prepare { bytes.inputStream() }
                val failure = runCatching { backup.restore(prepared, replace = true) }.exceptionOrNull()
                assertTrue("The injected write error should fail replacement", failure is android.database.sqlite.SQLiteException)
                assertTrue(folder.listFiles().orEmpty().none { it.name.startsWith("website-") })
            } finally {
                db.close()
            }
            val reopened = open()
            try {
                val saved = reopened.bookmarksDao().getAll().first().single()
                assertEquals("Keep", saved.title)
                assertEquals("Reading", reopened.tagDao().observeTagsWithCounts().first().single().name)
                assertEquals("<p>Existing offline article</p>",
                    reopened.bookmarkHtmlDao().getBookmarkHtml(saved.id)?.readableContentHtml)
            } finally {
                reopened.close()
            }
        } finally {
            scope.cancel()
            folder.deleteRecursively()
        }
    }

    private fun preferences(folder: File, scope: CoroutineScope) = SettingsPreferencesDataSourceImpl(
        PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(folder, "portable.preferences_pb") },
        ),
    )

    private companion object {
        const val PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jC6sAAAAASUVORK5CYII="
    }
}
