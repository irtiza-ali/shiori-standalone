package com.desarrollodroide.data.local.room

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.desarrollodroide.data.local.room.database.BookmarksDatabase
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StandaloneMigrationTest {
    @Test
    fun versionSevenLibraryOpensWithBookmarksTagsAndArticleIntact() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("migration-v7-", ".db", context.cacheDir)
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                db.execSQL(
                    """
                    CREATE TABLE bookmarks (
                        id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, title TEXT NOT NULL,
                        excerpt TEXT NOT NULL, author TEXT NOT NULL, is_public INTEGER NOT NULL,
                        created_at TEXT NOT NULL DEFAULT '', modified_date TEXT NOT NULL,
                        image_url TEXT NOT NULL, has_content INTEGER NOT NULL, has_archive INTEGER NOT NULL,
                        has_ebook INTEGER NOT NULL DEFAULT 0, tags TEXT NOT NULL,
                        create_archive INTEGER NOT NULL, create_ebook INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE TABLE tags (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, n_bookmarks INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE bookmark_html (id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, readableContentHtml TEXT NOT NULL)")
                db.execSQL("CREATE TABLE bookmark_tag_cross_ref (bookmarkId INTEGER NOT NULL, tagId INTEGER NOT NULL, PRIMARY KEY (bookmarkId, tagId))")
                db.execSQL(
                    """
                    INSERT INTO bookmarks VALUES (
                        10, 'https://example.com/old', 'Saved in version 7', '', '', 0, '',
                        '2024-01-02 03:04:05', '', 1, 0, 0,
                        '[{"id":2,"name":"Reading","selected":false,"nBookmarks":1}]', 0, 0
                    )
                    """.trimIndent(),
                )
                db.execSQL("INSERT INTO tags VALUES (2, 'Reading', 1)")
                db.execSQL("INSERT INTO bookmark_tag_cross_ref VALUES (10, 2)")
                db.execSQL("INSERT INTO bookmark_html VALUES (10, 'https://example.com/old', '<p>Saved article</p>')")
                db.version = 7
            }
            val migrated = Room.databaseBuilder(context, BookmarksDatabase::class.java, file.absolutePath)
                .addMigrations(
                    BookmarksDatabase.MIGRATION_7_8,
                    BookmarksDatabase.MIGRATION_8_9,
                    BookmarksDatabase.MIGRATION_9_10,
                )
                .build()
            try {
                val bookmark = requireNotNull(migrated.bookmarksDao().getBookmarkById(10))
                assertEquals("Saved in version 7", bookmark.title)
                assertEquals(2, bookmark.tags.single().id)
                assertNull(bookmark.metadataKey)
                assertNull(bookmark.articleRequestKey)
                assertEquals(1, migrated.tagDao().observeTagsWithCounts().first().single().nBookmarks)
                assertEquals("<p>Saved article</p>", migrated.bookmarkHtmlDao().getBookmarkHtml(10)?.readableContentHtml)
            } finally {
                migrated.close()
            }
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }
}
