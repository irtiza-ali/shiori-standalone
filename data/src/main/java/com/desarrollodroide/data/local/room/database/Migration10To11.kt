package com.desarrollodroide.data.local.room.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.desarrollodroide.data.backup.normalizedBookmarkUrl
import com.google.gson.JsonParser
import java.util.TreeMap

internal val migration10To11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE bookmarks_new (
                id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, title TEXT NOT NULL,
                excerpt TEXT NOT NULL, author TEXT NOT NULL, created_at TEXT NOT NULL,
                modified_date TEXT NOT NULL, image_url TEXT NOT NULL, has_content INTEGER NOT NULL,
                metadataKey TEXT, articleRequestKey TEXT, normalized_url TEXT NOT NULL
            )
        """)
        db.execSQL("""
            INSERT INTO bookmarks_new (id, url, title, excerpt, author, created_at, modified_date,
                image_url, has_content, metadataKey, articleRequestKey, normalized_url)
            SELECT id, url, title, excerpt, author, created_at, modified_date, image_url,
                has_content, metadataKey, articleRequestKey, url FROM bookmarks
        """)
        db.execSQL("""
            CREATE TEMP TABLE saved_bookmark_tags (
                bookmarkId INTEGER NOT NULL, tagId INTEGER NOT NULL, PRIMARY KEY(bookmarkId, tagId)
            )
        """)
        db.execSQL("""
            INSERT OR IGNORE INTO saved_bookmark_tags
            SELECT r.bookmarkId, r.tagId FROM bookmark_tag_cross_ref r
            JOIN bookmarks b ON b.id = r.bookmarkId JOIN tags t ON t.id = r.tagId
        """)
        backfillUrlAndTags(db)
        db.execSQL("""
            CREATE TEMP TABLE saved_bookmark_html AS
            SELECT h.* FROM bookmark_html h JOIN bookmarks b ON b.id = h.id
        """)
        db.execSQL("DROP TABLE bookmark_tag_cross_ref")
        db.execSQL("DROP TABLE bookmark_html")
        db.execSQL("DROP TABLE bookmarks")
        db.execSQL("ALTER TABLE bookmarks_new RENAME TO bookmarks")
        db.execSQL("CREATE INDEX index_bookmarks_normalized_url ON bookmarks (normalized_url)")
        db.execSQL("""
            CREATE TABLE bookmark_tag_cross_ref (
                bookmarkId INTEGER NOT NULL, tagId INTEGER NOT NULL, PRIMARY KEY(bookmarkId, tagId),
                FOREIGN KEY(bookmarkId) REFERENCES bookmarks(id) ON DELETE CASCADE,
                FOREIGN KEY(tagId) REFERENCES tags(id) ON DELETE CASCADE
            )
        """)
        db.execSQL("CREATE INDEX index_bookmark_tag_cross_ref_tagId ON bookmark_tag_cross_ref (tagId)")
        db.execSQL("INSERT INTO bookmark_tag_cross_ref SELECT bookmarkId, tagId FROM saved_bookmark_tags")
        db.execSQL("""
            CREATE TABLE bookmark_html (
                id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, readableContentHtml TEXT NOT NULL,
                FOREIGN KEY(id) REFERENCES bookmarks(id) ON DELETE CASCADE
            )
        """)
        db.execSQL("INSERT INTO bookmark_html SELECT id, url, readableContentHtml FROM saved_bookmark_html")
        db.execSQL("DROP TABLE saved_bookmark_tags")
        db.execSQL("DROP TABLE saved_bookmark_html")
    }
}

private fun backfillUrlAndTags(db: SupportSQLiteDatabase) {
    val originalTagIds = mutableSetOf<Long>()
    val tagsByName = TreeMap<String, Long>(String.CASE_INSENSITIVE_ORDER)
    db.query("SELECT id, name FROM tags ORDER BY id").use { tags ->
        while (tags.moveToNext()) {
            val id = tags.getLong(0)
            originalTagIds += id
            tagsByName.putIfAbsent(tags.getString(1), id)
        }
    }
    db.compileStatement("UPDATE bookmarks_new SET normalized_url = ? WHERE id = ?").use { update ->
        db.compileStatement("INSERT INTO tags(name, n_bookmarks) VALUES (?, 0)").use { insertTag ->
            db.compileStatement("INSERT OR IGNORE INTO saved_bookmark_tags VALUES (?, ?)").use { linkTag ->
                // Read the old bookmark table while writing only to the new table and tag tables.
                db.query("SELECT id, url, tags FROM bookmarks").use { bookmarks ->
                    while (bookmarks.moveToNext()) {
                        val id = bookmarks.getLong(0)
                        val url = bookmarks.getString(1)
                        val normalized = normalizedBookmarkUrl(url)
                        if (normalized != url) {
                            update.bindString(1, normalized)
                            update.bindLong(2, id)
                            update.executeUpdateDelete()
                        }
                        val legacyTags = runCatching { JsonParser.parseString(bookmarks.getString(2)).asJsonArray }
                            .getOrNull() ?: continue
                        for (tag in legacyTags) {
                            if (!tag.isJsonObject) continue
                            val fields = tag.asJsonObject
                            val oldId = runCatching { fields.get("id").asLong }.getOrNull()
                            val name = runCatching { fields.get("name").asString.trim() }.getOrNull()
                            // A newly assigned ID may also appear in the old JSON for a different tag.
                            val tagId = oldId?.takeIf { it in originalTagIds }
                                ?: name?.takeIf(String::isNotBlank)?.let {
                                    tagsByName.getOrPut(it) {
                                        insertTag.bindString(1, it)
                                        insertTag.executeInsert()
                                    }
                                } ?: continue
                            linkTag.bindLong(1, id)
                            linkTag.bindLong(2, tagId)
                            linkTag.executeInsert()
                        }
                    }
                }
            }
        }
    }
}
