package com.desarrollodroide.data.mapper

import com.desarrollodroide.data.local.room.entity.BookmarkEntity
import com.desarrollodroide.data.local.room.entity.BookmarkWithTags
import com.desarrollodroide.data.local.room.entity.TagEntity
import com.desarrollodroide.model.*

fun TagEntity.toDomainModel() = Tag(
    id = id,
    name = name,
    selected = false,
    nBookmarks = nBookmarks
)

fun Tag.toEntityModel() = TagEntity(
    id = id,
    name = name,
    nBookmarks = nBookmarks
)

fun BookmarkWithTags.toDomainModel() = bookmark.toDomainModel(tags.map { it.toDomainModel() }, annotationCount)

fun BookmarkEntity.toDomainModel(tags: List<Tag> = emptyList(), annotationCount: Int = 0) = Bookmark(
    id = id,
    url = url,
    title = title,
    excerpt = excerpt,
    author = author,
    createAt = createdAt,
    modified = modified,
    imageURL = imageURL,
    hasContent = hasContent,
    wordCount = wordCount,
    readingProgress = readingProgress,
    lastReadAt = lastReadAt,
    tags = tags,
    annotationCount = annotationCount,
)

fun Bookmark.toEntityModel(modified: String? = null) = BookmarkEntity(
    id = id,
    url = url,
    title = title,
    excerpt = excerpt,
    author = author,
    createdAt = createAt,
    modified = modified ?: this.modified,
    imageURL = imageURL,
    hasContent = hasContent,
    wordCount = wordCount,
    readingProgress = readingProgress,
    lastReadAt = lastReadAt,
)

