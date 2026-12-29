package com.desarrollodroide.pagekeeper.ui.feed.item

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.pagekeeper.ui.readablecontent.readingTimeLabel

@Composable
internal fun BookmarkReadingTime(bookmark: Bookmark) {
    if (!bookmark.hasContent) return
    val label = readingTimeLabel(bookmark.wordCount, bookmark.readingProgress) ?: return
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
