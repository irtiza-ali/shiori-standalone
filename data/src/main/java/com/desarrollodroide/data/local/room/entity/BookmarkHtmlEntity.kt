package com.desarrollodroide.data.local.room.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmark_html",
    indices = [Index(value = ["html_bytes"])],
    foreignKeys = [
        ForeignKey(entity = BookmarkEntity::class, parentColumns = ["id"], childColumns = ["id"], onDelete = ForeignKey.CASCADE),
    ],
)
data class BookmarkHtmlEntity(
    @PrimaryKey
    val id: Int,
    val url: String,
    val readableContentHtml: String,
    @ColumnInfo(name = "html_bytes", defaultValue = "0")
    val htmlBytes: Int = readableContentHtml.toByteArray(Charsets.UTF_8).size,
)
