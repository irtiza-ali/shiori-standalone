package com.desarrollodroide.model

enum class HighlightColor { YELLOW, GREEN, BLUE, PINK }

data class BookmarkAnnotation(
    val id: Long = 0,
    val bookmarkId: Int,
    val startOffset: Int? = null,
    val endOffset: Int? = null,
    val quote: String? = null,
    val prefixContext: String? = null,
    val suffixContext: String? = null,
    val color: HighlightColor? = null,
    val note: String? = null,
    val createdAt: String = serverTimestampNow(),
    val updatedAt: String = createdAt,
) {
    val isHighlight: Boolean get() = startOffset != null

    init {
        if (startOffset != null) {
            require(endOffset != null && startOffset >= 0 && endOffset > startOffset)
            require(!quote.isNullOrBlank() && quote.length == endOffset - startOffset && color != null)
        } else {
            require(endOffset == null && quote == null && prefixContext == null && suffixContext == null && color == null)
            require(!note.isNullOrBlank())
        }
    }
}
