package com.desarrollodroide.data.local.room.database

import android.content.Context
import android.util.Log
import com.desarrollodroide.data.local.room.dao.BookmarkAnnotationsDao
import com.desarrollodroide.data.local.room.entity.BookmarkAnnotationEntity
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import com.desarrollodroide.data.backup.BookmarkFiles
import androidx.sqlite.db.SupportSQLiteDatabase
import com.desarrollodroide.data.BuildConfig
import com.desarrollodroide.data.local.room.dao.BookmarksDao
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.dao.BookmarkHtmlDao
import com.desarrollodroide.data.local.room.dao.TagDao
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity
import com.desarrollodroide.data.local.room.entity.ArticleSearchEntity
import com.desarrollodroide.data.local.room.entity.articleSearchText
import com.desarrollodroide.data.local.room.entity.BookmarkTagCrossRef
import com.desarrollodroide.data.local.room.entity.TagEntity
import java.util.concurrent.Executors
import com.desarrollodroide.data.website.articleWordCount

@Database(
    entities = [BookmarkEntity::class, TagEntity::class, BookmarkHtmlEntity::class, BookmarkTagCrossRef::class, BookmarkAnnotationEntity::class, ArticleSearchEntity::class],
    version = 16
)
abstract class BookmarksDatabase : RoomDatabase() {

    abstract fun annotationsDao(): BookmarkAnnotationsDao
    abstract fun bookmarksDao(): BookmarksDao
    abstract fun tagDao(): TagDao
    abstract fun bookmarkHtmlDao(): BookmarkHtmlDao

    companion object {
        // Migraciones anteriores
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE bookmarks ADD COLUMN has_ebook INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE bookmarks ADD COLUMN create_ebook INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tags` (
                        `id` INTEGER PRIMARY KEY NOT NULL,
                        `name` TEXT NOT NULL,
                        `n_bookmarks` INTEGER NOT NULL
                    )
                    """
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bookmark_html` (
                        `id` INTEGER PRIMARY KEY NOT NULL,
                        `url` TEXT NOT NULL,
                        `readableContentHtml` TEXT NOT NULL
                    )
                    """
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `bookmark_tag_cross_ref` (
                        `bookmarkId` INTEGER NOT NULL,
                        `tagId` INTEGER NOT NULL,
                        PRIMARY KEY(`bookmarkId`, `tagId`)
                    )
                """)
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN created_at TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN metadataKey TEXT")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN articleRequestKey TEXT")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmark_tag_cross_ref_tagId ON bookmark_tag_cross_ref (tagId)")
            }
        }

        val MIGRATION_10_11 = migration10To11

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN word_count INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN reading_progress REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN last_read_at INTEGER")
                db.compileStatement("UPDATE bookmarks SET word_count = ? WHERE id = ?").use { update ->
                    // Keep oversized legacy copies intact and out of the CursorWindow.
                    db.query("""
                        SELECT h.id, h.readableContentHtml
                        FROM bookmark_html h JOIN bookmarks b ON h.id = b.id AND h.url = b.url
                        WHERE b.has_content = 1
                        AND length(CAST(h.readableContentHtml AS BLOB)) <= ?
                    """.trimIndent(), arrayOf(BookmarkFiles.MAX_ARTICLE)).use { rows ->
                        while (rows.moveToNext()) {
                            update.bindLong(1, articleWordCount(rows.getString(1)).toLong())
                            update.bindLong(2, rows.getLong(0))
                            update.executeUpdateDelete()
                        }
                    }
                }
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS bookmark_annotations (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, bookmarkId INTEGER NOT NULL, startOffset INTEGER, endOffset INTEGER, quote TEXT, prefixContext TEXT, suffixContext TEXT, color TEXT, note TEXT, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL, FOREIGN KEY(bookmarkId) REFERENCES bookmarks(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmark_annotations_bookmarkId ON bookmark_annotations (bookmarkId)")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_has_content_last_read_at_id ON bookmarks (has_content ASC, last_read_at DESC, id DESC)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmark_html ADD COLUMN html_bytes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE bookmark_html SET html_bytes = length(CAST(readableContentHtml AS BLOB))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmark_html_html_bytes ON bookmark_html (html_bytes)")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmark_html ADD COLUMN plain_text TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `article_search` USING FTS4(`plain_text` TEXT NOT NULL, tokenize=unicode61, content=`bookmark_html`)")
                // Limit each read to the current article size cap so older large copies fit in a CursorWindow.
                db.query("SELECT id, CASE WHEN html_bytes <= 786432 THEN readableContentHtml ELSE substr(readableContentHtml, 1, 196608) END FROM bookmark_html").use { rows ->
                    db.compileStatement("UPDATE bookmark_html SET plain_text = ? WHERE id = ?").use { update ->
                        while (rows.moveToNext()) {
                            update.bindString(1, articleSearchText(rows.getString(1)))
                            update.bindLong(2, rows.getLong(0))
                            update.executeUpdateDelete()
                        }
                    }
                }
                db.execSQL("INSERT INTO article_search(article_search) VALUES ('rebuild')")
            }
        }

        fun create(context: Context): BookmarksDatabase {
            return Room.databaseBuilder(
                context,
                BookmarksDatabase::class.java, "bookmarks_database"
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                )
                .logQueriesIf(BuildConfig.DEBUG)
                .build()
        }

        /**
         * Logs SQL statements in debug builds. Bind values may contain user data or article HTML.
         */
        internal fun <T : RoomDatabase> RoomDatabase.Builder<T>.logQueriesIf(
            enabled: Boolean,
        ): RoomDatabase.Builder<T> =
            if (enabled) {
                setQueryCallback({ sqlQuery, _ ->
                    Log.d("SQL Query", sqlQuery)
                }, Executors.newSingleThreadExecutor())
            } else {
                this
            }
    }
}
