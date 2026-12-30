package com.desarrollodroide.data.local.room.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Fts4
import androidx.room.FtsOptions
import org.jsoup.Jsoup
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
    @ColumnInfo(name = "plain_text", defaultValue = "''")
    val plainText: String = articleSearchText(readableContentHtml),
)


@Fts4(contentEntity = BookmarkHtmlEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "article_search")
data class ArticleSearchEntity(@ColumnInfo(name = "plain_text") val plainText: String)

internal fun articleSearchText(html: String): String = Jsoup.parseBodyFragment(html).body().text()
