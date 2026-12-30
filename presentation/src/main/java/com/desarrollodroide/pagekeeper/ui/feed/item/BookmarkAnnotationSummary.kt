package com.desarrollodroide.pagekeeper.ui.feed.item

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.pagekeeper.R

@Composable
internal fun BookmarkAnnotationSummary(bookmark: Bookmark, onOpen: ((Bookmark) -> Unit)?) {
    if (bookmark.noteCount == 0 && bookmark.highlightCount == 0) return

    val notes = pluralStringResource(R.plurals.bookmark_note_count, bookmark.noteCount, bookmark.noteCount)
    val highlights = pluralStringResource(
        R.plurals.bookmark_highlight_count, bookmark.highlightCount, bookmark.highlightCount,
    )
    val modifier = if (onOpen == null) Modifier else Modifier.clickable(
        role = Role.Button,
        onClickLabel = stringResource(R.string.reader_annotations),
        onClick = { onOpen(bookmark) },
    )
    Text(
        text = stringResource(R.string.bookmark_annotation_summary, notes, highlights),
        style = MaterialTheme.typography.labelMedium,
        color = if (onOpen == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(vertical = 2.dp),
    )
}
