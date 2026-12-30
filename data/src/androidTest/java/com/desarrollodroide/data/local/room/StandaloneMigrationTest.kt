package com.desarrollodroide.data.local.room

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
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
    fun versionSevenLibraryOpensWithBookmarksTagsAndArticleIntact() = checkUpgradeFrom(7)

    @Test
    fun versionEightLibraryOpensWithBookmarksTagsAndArticleIntact() = checkUpgradeFrom(8)

    @Test
    fun versionNineLibraryOpensWithBookmarksTagsAndArticleIntact() = checkUpgradeFrom(9)

    @Test
    fun versionTenRecoversTagsWithoutConfusingNewAndLegacyIds() = checkUpgradeFrom(10)

    @Test
    fun versionElevenBackfillsWordCountForAnExistingOfflineArticle() = checkUpgradeFrom(11)

    @Test
    fun versionTwelveAddsAnnotationsWithoutChangingTheArticle() = checkUpgradeFrom(12)

    @Test
    fun migrationLeavesOversizedLegacyCopiesIntactAndOpensTheLibrary() = checkUpgradeFrom(11, oversized = true)

    private fun checkUpgradeFrom(version: Int, oversized: Boolean = false) = runBlocking {
        val html = if (oversized) "<p>" + "x".repeat(4 * 1024 * 1024) + "</p>" else "<p>Saved article café</p>"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("migration-v$version-", ".db", context.cacheDir)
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
                        10, 'HTTPS://WWW.Example.com:443/old#heading', 'Saved in version 7', '', '', 0, '',
                        '2024-01-02 03:04:05', '', 1, 0, 0,
                        '[{"id":2,"name":"Reading","selected":false,"nBookmarks":1}]', 0, 0
                    )
                    """.trimIndent(),
                )
                db.execSQL("INSERT INTO tags VALUES (2, 'Reading', 1)")
                if (version < 10) db.execSQL("INSERT INTO bookmark_tag_cross_ref VALUES (10, 2)")
                db.execSQL("INSERT INTO bookmark_tag_cross_ref VALUES (99, 2)")
                db.execSQL("INSERT INTO bookmark_tag_cross_ref VALUES (10, 99)")
                db.execSQL("INSERT INTO bookmark_html VALUES (99, 'https://example.com/orphan', '<p>Orphan</p>')")
                db.execSQL(
                    "INSERT INTO bookmark_html VALUES (10, 'HTTPS://WWW.Example.com:443/old#heading', ?)",
                    arrayOf(html),
                )
                if (version >= 8) db.execSQL("ALTER TABLE bookmarks ADD COLUMN metadataKey TEXT")
                if (version >= 9) db.execSQL("ALTER TABLE bookmarks ADD COLUMN articleRequestKey TEXT")
                if (version >= 10) {
                    db.execSQL("CREATE INDEX index_bookmark_tag_cross_ref_tagId ON bookmark_tag_cross_ref (tagId)")
                    db.execSQL("UPDATE bookmarks SET metadataKey = 'meta-10', articleRequestKey = 'article-10' WHERE id = 10")
                    // Recovering Science allocates ID 3. The next legacy entry uses that ID for History.
                    db.execSQL(
                        "UPDATE bookmarks SET tags = ? WHERE id = 10",
                        arrayOf("""[{"id":2,"name":"Reading"},{"id":-1,"name":"Science"},{"id":3,"name":"History"}]"""),
                    )
                }
                db.version = minOf(version, 10)
            }
            if (version >= 11) {
                val config = SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(file.absolutePath)
                    .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                        override fun onCreate(db: SupportSQLiteDatabase) = error("Expected the existing library")
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                            BookmarksDatabase.MIGRATION_10_11.migrate(db)
                            if (version >= 12) BookmarksDatabase.MIGRATION_11_12.migrate(db)
                        }
                    })
                    .build()
                FrameworkSQLiteOpenHelperFactory().create(config).use { it.writableDatabase }
            }
            val migrated = Room.databaseBuilder(context, BookmarksDatabase::class.java, file.absolutePath)
                .addMigrations(
                    BookmarksDatabase.MIGRATION_7_8,
                    BookmarksDatabase.MIGRATION_8_9,
                    BookmarksDatabase.MIGRATION_9_10,
                    BookmarksDatabase.MIGRATION_10_11,
                    BookmarksDatabase.MIGRATION_11_12,
                    BookmarksDatabase.MIGRATION_12_13,
                    BookmarksDatabase.MIGRATION_13_14,
                    BookmarksDatabase.MIGRATION_14_15,
                    BookmarksDatabase.MIGRATION_15_16,
                )
                .build()
            try {
                val bookmark = requireNotNull(migrated.bookmarksDao().getBookmarkWithTags(10))
                assertEquals("Saved in version 7", bookmark.bookmark.title)
                val expectedTags = if (version >= 10) mapOf("Reading" to 2, "Science" to 3, "History" to 4)
                else mapOf("Reading" to 2)
                assertEquals(expectedTags, bookmark.tags.associate { it.name to it.id })
                assertEquals("https://www.example.com/old", bookmark.bookmark.normalizedUrl)
                assertNull(migrated.bookmarkHtmlDao().getBookmarkHtml(99))
                assertEquals(if (version >= 10) "meta-10" else null, bookmark.bookmark.metadataKey)
                assertEquals(if (version >= 10) "article-10" else null, bookmark.bookmark.articleRequestKey)
                assertEquals(
                    expectedTags.keys.associateWith { 1 },
                    migrated.tagDao().observeTagsWithCounts().first().associate { it.name to it.nBookmarks },
                )
                assertEquals(emptyList<Any>(), migrated.annotationsDao().observe(10).first())
                assertEquals(if (oversized) 0 else 3, bookmark.bookmark.wordCount)
                assertEquals(0f, bookmark.bookmark.readingProgress, 0f)
                assertNull(bookmark.bookmark.lastReadAt)
                if (!oversized) {
                    assertEquals(1, migrated.bookmarksDao().countShown(
                        "café", emptyList(), false, false, null,
                    ).first())
                }
                assertEquals(html.toByteArray(Charsets.UTF_8).size.toLong(), migrated.bookmarkHtmlDao().observeArticleBytes().first())
                if (oversized) {
                    migrated.openHelper.readableDatabase.query(
                        "SELECT length(readableContentHtml) FROM bookmark_html WHERE id = 10",
                    ).use { cursor ->
                        check(cursor.moveToFirst())
                        assertEquals(html.length, cursor.getInt(0))
                    }
                } else {
                    assertEquals(html, migrated.bookmarkHtmlDao().getBookmarkHtml(10)?.readableContentHtml)
                }
            } finally {
                migrated.close()
            }
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }
}
