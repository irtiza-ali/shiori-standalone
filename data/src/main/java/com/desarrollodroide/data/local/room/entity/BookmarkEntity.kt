package com.desarrollodroide.data.local.room.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import com.desarrollodroide.data.backup.normalizedBookmarkUrl
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks", indices = [Index("normalized_url"),
    Index(
        value = ["has_content", "last_read_at", "id"],
        orders = [Index.Order.ASC, Index.Order.DESC, Index.Order.DESC],
    ),])
data class BookmarkEntity(
    @PrimaryKey
    val id: Int,
    val url: String,
    val title: String,
    val excerpt: String,
    val author: String,
    @ColumnInfo(name = "created_at")
    val createdAt: String,
    @ColumnInfo(name = "modified_date")
    val modified: String,
    @ColumnInfo(name = "image_url")
    val imageURL: String,
    @ColumnInfo(name = "has_content")
    val hasContent: Boolean,
    val metadataKey: String? = null,
    val articleRequestKey: String? = null,
    @ColumnInfo(name = "normalized_url") val normalizedUrl: String = normalizedBookmarkUrl(url),
    @ColumnInfo(name = "word_count", defaultValue = "0") val wordCount: Int = 0,
    @ColumnInfo(name = "reading_progress", defaultValue = "0") val readingProgress: Float = 0f,
    @ColumnInfo(name = "last_read_at") val lastReadAt: Long? = null,
)