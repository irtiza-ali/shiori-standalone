package com.desarrollodroide.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.desarrollodroide.data.local.room.entity.BookmarkAnnotationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkAnnotationsDao {
    @Query("SELECT * FROM bookmark_annotations WHERE bookmarkId = :bookmarkId ORDER BY startOffset ASC, createdAt ASC, id ASC")
    fun observe(bookmarkId: Int): Flow<List<BookmarkAnnotationEntity>>

    @Query("SELECT COUNT(*) FROM bookmark_annotations WHERE bookmarkId = :bookmarkId")
    fun observeCount(bookmarkId: Int): Flow<Int>

    @Query("SELECT * FROM bookmark_annotations ORDER BY id")
    suspend fun getAll(): List<BookmarkAnnotationEntity>

    @Query("SELECT * FROM bookmark_annotations WHERE id = :id AND bookmarkId = :bookmarkId")
    suspend fun get(id: Long, bookmarkId: Int): BookmarkAnnotationEntity?

    @Insert
    suspend fun insert(annotation: BookmarkAnnotationEntity): Long

    @Insert
    suspend fun insertAll(annotations: List<BookmarkAnnotationEntity>)

    @Query("UPDATE bookmark_annotations SET color = :color, note = :note, updatedAt = :updatedAt WHERE id = :id AND bookmarkId = :bookmarkId")
    suspend fun update(id: Long, bookmarkId: Int, color: String?, note: String?, updatedAt: String): Int

    @Query("DELETE FROM bookmark_annotations WHERE id = :id AND bookmarkId = :bookmarkId")
    suspend fun delete(id: Long, bookmarkId: Int)

    @Query("DELETE FROM bookmark_annotations WHERE bookmarkId = :bookmarkId")
    suspend fun deleteForBookmark(bookmarkId: Int)

    @Query("DELETE FROM bookmark_annotations WHERE bookmarkId = :bookmarkId AND startOffset IS NOT NULL")
    suspend fun deleteHighlights(bookmarkId: Int)

    @Query("DELETE FROM bookmark_annotations WHERE startOffset IS NOT NULL")
    suspend fun deleteAllHighlights()
}
