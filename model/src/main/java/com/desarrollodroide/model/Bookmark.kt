package com.desarrollodroide.model

data class Bookmark (
    val id: Int = 0,
    val url: String,
    val title: String,
    val excerpt: String = "",
    val author: String = "",
    val createAt: String = serverTimestampNow(),
    val modified: String = createAt,
    val imageURL: String = "",
    val hasContent: Boolean = false,
    val tags: List<Tag> = emptyList(),
    val wordCount: Int = 0,
    val readingProgress: Float = 0f,
    val lastReadAt: Long? = null,
    val noteCount: Int = 0,
    val highlightCount: Int = 0,
) {
    companion object {
        fun mock() = Bookmark(
            id = -1,
            url = "url",
            title = "Bookmark title",
            excerpt = "A detailed description of the bookmark, explaining its significance, context, and why it was saved.",
            author = "John Doe",
            createAt = "2024-09-25 05:53:11",
            modified = "2024-03-19 15:44:40",
            imageURL = "https://fastly.picsum.photos/id/12/2500/1667.jpg?hmac=Pe3284luVre9ZqNzv1jMFpLihFI6lwq7TPgMSsNXw2w",
            hasContent = true,
            tags = listOf(Tag(id = 1 ,name = "tag1"), Tag(id = 2, name = "tag2")),
        )
    }
}
