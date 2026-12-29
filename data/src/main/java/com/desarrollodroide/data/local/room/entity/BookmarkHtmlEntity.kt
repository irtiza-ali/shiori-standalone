package com.desarrollodroide.data.local.room.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmark_html",
    foreignKeys = [
        ForeignKey(entity = BookmarkEntity::class, parentColumns = ["id"], childColumns = ["id"], onDelete = ForeignKey.CASCADE),
    ],
)
data class BookmarkHtmlEntity(
    @PrimaryKey
    val id: Int,
    val url: String,
    val readableContentHtml: String
)
