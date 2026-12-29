package com.desarrollodroide.data.local.room.dao

import androidx.room.Dao
import kotlinx.coroutines.flow.Flow
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.desarrollodroide.data.local.room.entity.BookmarkHtmlEntity

@Dao
interface BookmarkHtmlDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(bookmarkHtml: BookmarkHtmlEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAll(articles: List<BookmarkHtmlEntity>)

    @Query("SELECT * FROM bookmark_html WHERE id IN (:bookmarkIds)")
    suspend fun getBookmarkHtmlBatch(bookmarkIds: List<Int>): List<BookmarkHtmlEntity>

    @Query("""
        SELECT h.id FROM bookmark_html h JOIN bookmarks b ON h.id = b.id AND h.url = b.url
        WHERE length(trim(h.readableContentHtml, char(9, 10, 11, 12, 13, 32))) > 0
    """)
    suspend fun getOwnedArticleIds(): List<Int>

    @Query("SELECT * FROM bookmark_html WHERE id = :bookmarkId")
    suspend fun getBookmarkHtml(bookmarkId: Int): BookmarkHtmlEntity?

    @Query("SELECT * FROM bookmark_html WHERE id = :bookmarkId")
    fun observeBookmarkHtml(bookmarkId: Int): Flow<BookmarkHtmlEntity?>

    @Query("SELECT COALESCE(SUM(html_bytes), 0) FROM bookmark_html INDEXED BY index_bookmark_html_html_bytes")
    fun observeArticleBytes(): Flow<Long>

    @Query("DELETE FROM bookmark_html WHERE id = :bookmarkId")
    suspend fun deleteBookmarkHtml(bookmarkId: Int)

    @Query("DELETE FROM bookmark_html WHERE id IN (:ids)")
    suspend fun deleteBookmarkHtmlByIds(ids: List<Int>)

    /**
     * Cached article text is per account. Bookmark ids restart per server, so leaving these behind
     * at logout means the next person to sign in can be served the previous one's article for the
     * same id, which is exactly what the offline fallback does when it cannot reach the server.
     */
    @Query("DELETE FROM bookmark_html")
    suspend fun deleteAll()

    /** Nothing else ever removes a row here, so the cache only grows. Sync prunes it. */
    @Query("DELETE FROM bookmark_html WHERE id NOT IN (SELECT id FROM bookmarks)")
    suspend fun deleteOrphanedHtml()
}