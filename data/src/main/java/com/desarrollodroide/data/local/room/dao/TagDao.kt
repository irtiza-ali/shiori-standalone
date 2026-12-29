package com.desarrollodroide.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.desarrollodroide.data.local.room.entity.TagEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TagDao {
    @Insert
    suspend fun insertLocalTag(tag: TagEntity): Long

    @Query("""
        SELECT t.id, t.name, COUNT(b.id) AS n_bookmarks FROM tags t
        LEFT JOIN bookmark_tag_cross_ref bt ON t.id = bt.tagId
        LEFT JOIN bookmarks b ON bt.bookmarkId = b.id
        GROUP BY t.id ORDER BY t.name COLLATE NOCASE, t.id
    """)
    fun observeTagsWithCounts(): Flow<List<TagEntity>>


    @Query("SELECT * FROM tags")
    fun getAllTags(): Flow<List<TagEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTag(tag: TagEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTags(tags: List<TagEntity>)

    @Query("SELECT COUNT(*) FROM bookmark_tag_cross_ref WHERE tagId = :tagId")
    suspend fun countBookmarksWithTag(tagId: Int): Int

    @Query("DELETE FROM tags")
    suspend fun deleteAllTags()

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTagById(tagId: Int)

    @Query("UPDATE tags SET name = :name WHERE id = :tagId")
    suspend fun renameTag(tagId: Int, name: String)
}
