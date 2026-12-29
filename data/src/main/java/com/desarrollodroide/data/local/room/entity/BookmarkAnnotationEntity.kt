package com.desarrollodroide.data.local.room.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor

@Entity(
    tableName = "bookmark_annotations",
    foreignKeys = [ForeignKey(
        entity = BookmarkEntity::class,
        parentColumns = ["id"],
        childColumns = ["bookmarkId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("bookmarkId")],
)
data class BookmarkAnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val bookmarkId: Int,
    val startOffset: Int?,
    val endOffset: Int?,
    val quote: String?,
    val prefixContext: String?,
    val suffixContext: String?,
    val color: String?,
    val note: String?,
    val createdAt: String,
    val updatedAt: String,
) {
    internal fun toDomain() = BookmarkAnnotation(
        id, bookmarkId, startOffset, endOffset, quote, prefixContext, suffixContext,
        color?.let(HighlightColor::valueOf), note, createdAt, updatedAt,
    )
}

internal fun BookmarkAnnotation.toEntity() = BookmarkAnnotationEntity(
    id, bookmarkId, startOffset, endOffset, quote, prefixContext, suffixContext,
    color?.name, note, createdAt, updatedAt,
)
