package com.desarrollodroide.data.local.room.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.desarrollodroide.data.local.room.entity.BookmarkWithTags
import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.BookmarkTagCrossRef
import kotlinx.coroutines.flow.Flow

/** Below the 999 variables SQLite allows in one statement up to Android 11. */
internal const val MAX_IDS_PER_STATEMENT = 900

private const val BOOKMARK_FILTER = """
        WHERE (:searchText = ''
            OR instr(lower(title), lower(:searchText)) > 0
            OR instr(lower(excerpt), lower(:searchText)) > 0
            OR instr(lower(url), lower(:searchText)) > 0)
        AND CASE
            WHEN :onlyHiddenTag THEN EXISTS (
                SELECT 1 FROM bookmark_tag_cross_ref
                WHERE bookmark_tag_cross_ref.bookmarkId = bookmarks.id
                AND bookmark_tag_cross_ref.tagId = :hiddenTagId)
            ELSE (:hiddenTagId IS NULL OR NOT EXISTS (
                SELECT 1 FROM bookmark_tag_cross_ref
                WHERE bookmark_tag_cross_ref.bookmarkId = bookmarks.id
                AND bookmark_tag_cross_ref.tagId = :hiddenTagId))
            AND (NOT :filterByTags OR EXISTS (
                SELECT 1 FROM bookmark_tag_cross_ref
                WHERE bookmark_tag_cross_ref.bookmarkId = bookmarks.id
                AND bookmark_tag_cross_ref.tagId IN (:tagIds)))
        END
"""

private const val IN_PROGRESS = " AND has_content = 1 AND reading_progress > 0.01 AND reading_progress < 0.99"

private const val PAGE_COLUMNS = """
    SELECT bookmarks.*, CASE WHEN :includeAnnotationCount THEN (
        SELECT COUNT(*) FROM bookmark_annotations WHERE bookmarkId = bookmarks.id
    ) ELSE 0 END AS annotationCount FROM bookmarks
"""

@Dao
interface BookmarksDao {

  @Query("SELECT COALESCE(MAX(id), 0) FROM bookmarks WHERE id > 0")
  suspend fun maxLocalBookmarkId(): Int

  @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE image_url = :url)")
  suspend fun referencesImage(url: String): Boolean

  @Query("SELECT DISTINCT image_url FROM bookmarks WHERE image_url LIKE 'file:%'")
  suspend fun localImageUrls(): List<String>

  @Query("SELECT DISTINCT image_url FROM bookmarks WHERE image_url LIKE 'file:%' ORDER BY image_url")
  fun observeLocalImageUrls(): Flow<List<String>>

  @Query("UPDATE bookmarks SET image_url = :replacement WHERE image_url = :old")
  suspend fun replaceImageUrl(old: String, replacement: String)

  @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE normalized_url = :url AND id != :exceptId)")
  suspend fun containsUrl(url: String, exceptId: Int): Boolean

  @Query("UPDATE bookmarks SET articleRequestKey = :key WHERE id = :id AND url = :url")
  suspend fun setArticleRequest(id: Int, url: String, key: String): Int

  @Query("UPDATE bookmarks SET articleRequestKey = :previousKey WHERE id = :id AND articleRequestKey = :failedKey")
  suspend fun restoreArticleRequest(id: Int, failedKey: String, previousKey: String?)

  @Query("UPDATE bookmarks SET has_content = 1, word_count = :wordCount WHERE id = :id AND articleRequestKey = :key")
  suspend fun markArticleSaved(id: Int, key: String, wordCount: Int): Int

  @Query("""
    UPDATE bookmarks SET reading_progress = :progress, last_read_at = :lastReadAt
    WHERE id = :id AND url = :url AND has_content = 1
  """)
  suspend fun updateReadingPosition(id: Int, url: String, progress: Float, lastReadAt: Long): Int

  @Query("UPDATE bookmarks SET has_content = 0, articleRequestKey = NULL, word_count = 0, reading_progress = 0, last_read_at = NULL WHERE id = :id")
  suspend fun clearArticle(id: Int)

  @Query("UPDATE bookmarks SET has_content = 0, articleRequestKey = NULL, word_count = 0, reading_progress = 0, last_read_at = NULL WHERE has_content = 1 OR articleRequestKey IS NOT NULL")
  suspend fun clearArticles()

  @Query("UPDATE bookmarks SET metadataKey = :key WHERE id = :id AND url = :url")
  suspend fun setMetadataKey(id: Int, url: String, key: String): Int

  @Query("""
    UPDATE bookmarks SET
      title = CASE WHEN title = '' OR title = url THEN COALESCE(:title, title) ELSE title END,
      excerpt = CASE WHEN excerpt = '' THEN COALESCE(:excerpt, excerpt) ELSE excerpt END,
      image_url = COALESCE(:image, image_url)
    WHERE id = :id AND metadataKey = :key
  """)
  suspend fun applyWebsiteMetadata(id: Int, key: String, title: String?, excerpt: String?, image: String?): Int

  @Transaction
  suspend fun replaceWebsiteMetadata(id: Int, key: String, title: String?, excerpt: String?, image: String?): String? {
    val previous = getBookmarkById(id)?.takeIf { it.metadataKey == key } ?: return null
    return previous.imageURL.takeIf { applyWebsiteMetadata(id, key, title, excerpt, image) == 1 }
  }


  // Basic CRUD operations

  /**
   * Retrieves all bookmarks from the database.
   * @return A Flow of List<BookmarkEntity> representing all bookmarks.
   */
  @Query("SELECT * FROM bookmarks WHERE id > :afterId ORDER BY id LIMIT :limit")
  suspend fun maintenancePage(afterId: Long, limit: Int): List<BookmarkEntity>

  @Query("SELECT * FROM bookmarks")
  fun getAll(): Flow<List<BookmarkEntity>>

  /**
   * Inserts a list of bookmarks into the database, replacing any existing entries with the same IDs.
   * @param bookmarks The list of BookmarkEntity objects to insert.
   */
  @Upsert
  suspend fun insertAll(bookmarks: List<BookmarkEntity>)

  /**
   * Deletes all bookmarks from the database.
   */
  @Query("DELETE FROM bookmarks")
  suspend fun deleteAll()

  /**
   * Deletes a specific bookmark by its ID.
   * @param bookmarkId The ID of the bookmark to delete.
   * @return The number of rows affected (should be 1 if successful, 0 if the bookmark was not found).
   */
  @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
  suspend fun deleteBookmarkById(bookmarkId: Int): Int

  // Keep the header count and paged results on the same SQL predicate.
  @Query("SELECT COUNT(*) FROM bookmarks " + BOOKMARK_FILTER +
      " AND (NOT :continueReading OR (has_content = 1 AND reading_progress > 0.01 AND reading_progress < 0.99))")
  fun countShown(
    searchText: String,
    tagIds: List<Int>,
    filterByTags: Boolean,
    onlyHiddenTag: Boolean,
    hiddenTagId: Int?,
    continueReading: Boolean = false,
  ): Flow<Int>

  @Transaction
  @Query(PAGE_COLUMNS + BOOKMARK_FILTER + " ORDER BY id DESC")
  fun getFilteredPagingBookmarks(
    searchText: String,
    tagIds: List<Int>,
    filterByTags: Boolean,
    onlyHiddenTag: Boolean,
    hiddenTagId: Int?,
    includeAnnotationCount: Boolean = true,
  ): PagingSource<Int, BookmarkWithTags>

  @Transaction
  @Query(PAGE_COLUMNS + BOOKMARK_FILTER + IN_PROGRESS + " ORDER BY last_read_at DESC, id DESC")
  fun getContinueReadingPagingBookmarks(
    searchText: String,
    tagIds: List<Int>,
    filterByTags: Boolean,
    onlyHiddenTag: Boolean,
    hiddenTagId: Int?,
    includeAnnotationCount: Boolean = true,
  ): PagingSource<Int, BookmarkWithTags>

  // Paging operations

  @Transaction
  @Query("SELECT *, 0 AS annotationCount FROM bookmarks")
  fun getAllWithTags(): Flow<List<BookmarkWithTags>>

  @Query("SELECT * FROM bookmarks WHERE id = :id")
  fun observeBookmark(id: Int): Flow<BookmarkEntity?>

  @Transaction
  @Query("SELECT *, 0 AS annotationCount FROM bookmarks WHERE id = :id")
  fun observeBookmarkWithTags(id: Int): Flow<BookmarkWithTags?>

  @Transaction
  @Query("SELECT *, 0 AS annotationCount FROM bookmarks WHERE id = :id")
  suspend fun getBookmarkWithTags(id: Int): BookmarkWithTags?

  @Transaction
  @Query("SELECT *, 0 AS annotationCount FROM bookmarks WHERE id IN (:ids)")
  suspend fun getBookmarksWithTags(ids: List<Int>): List<BookmarkWithTags>

  @Query("SELECT * FROM bookmarks WHERE id = :bookmarkId")
  suspend fun getBookmarkById(bookmarkId: Int): BookmarkEntity?

  @Query("SELECT * FROM bookmarks WHERE id IN (:ids)")
  suspend fun getBookmarksByIds(ids: List<Int>): List<BookmarkEntity>

  @Query("DELETE FROM bookmarks WHERE id IN (:ids)")
  suspend fun deleteBookmarksByIds(ids: List<Int>)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertBookmarkTagCrossRefs(crossRefs: List<BookmarkTagCrossRef>)

  @Query("DELETE FROM bookmark_tag_cross_ref WHERE bookmarkId IN (:ids) AND tagId = :tagId")
  suspend fun removeBookmarkTagLinks(ids: List<Int>, tagId: Int)

  @Query("DELETE FROM bookmark_tag_cross_ref WHERE bookmarkId IN (:ids)")
  suspend fun deleteTagCrossRefsForBookmarks(ids: List<Int>)

  @Update
  suspend fun updateBookmark(bookmark: BookmarkEntity)

  @Transaction
  suspend fun insertPageWithTags(rows: List<BookmarkWithTags>) {
    rows.associateBy { it.bookmark.id }.values.chunked(MAX_IDS_PER_STATEMENT).forEach { batch ->
      insertAll(batch.map { it.bookmark })
      deleteTagCrossRefsForBookmarks(batch.map { it.bookmark.id })
      insertBookmarkTagCrossRefs(batch.flatMap { row -> row.tags.map { BookmarkTagCrossRef(row.bookmark.id, it.id) } })
    }
  }

  @Transaction
  suspend fun updateBookmarkWithTags(bookmark: BookmarkEntity, tagIds: List<Int>) {
    updateBookmark(bookmark)
    deleteTagCrossRefsForBookmarks(listOf(bookmark.id))
    insertBookmarkTagCrossRefs(tagIds.map { BookmarkTagCrossRef(bookmark.id, it) })
  }
}
