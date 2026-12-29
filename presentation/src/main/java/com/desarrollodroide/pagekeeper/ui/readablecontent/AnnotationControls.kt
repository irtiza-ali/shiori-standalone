package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desarrollodroide.data.local.preferences.ReaderBackground
import com.desarrollodroide.model.BookmarkAnnotation
import com.desarrollodroide.model.HighlightColor

@Composable
internal fun HighlightPill(
    annotation: BookmarkAnnotation,
    articleSurface: Color,
    background: ReaderBackground,
    onColor: (HighlightColor) -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier, shape = CircleShape, tonalElevation = 6.dp, shadowElevation = 6.dp) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HighlightSwatches(annotation.color, articleSurface, background, onColor)
            IconButton(onClick = onEdit) {
                Icon(Icons.Outlined.Edit, if (annotation.note.isNullOrBlank()) stringResource(R.string.reader_add_note) else stringResource(R.string.reader_edit_note))
            }
            IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.reader_copy_quote)) }
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Delete, stringResource(R.string.reader_remove_highlight), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun HighlightSwatches(
    current: HighlightColor?,
    articleSurface: Color,
    background: ReaderBackground,
    onColor: (HighlightColor) -> Unit,
) {
    HighlightColor.entries.forEach { color ->
        val ink = color.ink(articleSurface, background)
        IconButton(
            onClick = { onColor(color) },
            modifier = Modifier.size(40.dp).semantics { selected = color == current },
        ) {
            val label = stringResource(when (color) {
                HighlightColor.YELLOW -> R.string.highlight_yellow
                HighlightColor.GREEN -> R.string.highlight_green
                HighlightColor.BLUE -> R.string.highlight_blue
                HighlightColor.PINK -> R.string.highlight_pink
            })
            Box(Modifier.size(24.dp).clip(CircleShape).background(ink.background), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.Check, label,
                    tint = if (current == color) ink.text else Color.Transparent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
internal fun AnnotationNoteCard(
    annotation: BookmarkAnnotation?,
    draft: String,
    onDraftChange: (String) -> Unit,
    articleSurface: Color,
    background: ReaderBackground,
    maxHeight: Dp,
    onColor: (HighlightColor) -> Unit,
    onSave: (String) -> Unit,
    onRemoveNote: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    saving: Boolean = false,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focus) {
        focus.requestFocus()
        keyboard?.show()
    }

    Surface(
        modifier.fillMaxWidth().heightIn(max = maxHeight),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 8.dp, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (annotation?.isHighlight == true) {
                QuoteCard(annotation, articleSurface, background)
                Row { HighlightSwatches(annotation.color, articleSurface, background, onColor) }
            } else {
                Text(stringResource(R.string.reader_note_on_article), style = MaterialTheme.typography.titleMedium)
            }
            TextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(stringResource(R.string.reader_note)) },
                minLines = 2,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!annotation?.note.isNullOrBlank()) {
                    IconButton(onClick = onRemoveNote) {
                        Icon(Icons.Outlined.Delete, stringResource(R.string.reader_delete_note), tint = MaterialTheme.colorScheme.error)
                    }
                }
                Box(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) }
                Button(onClick = { onSave(draft.trim()) }, enabled = draft.isNotBlank() && !saving) { Text(stringResource(R.string.action_save)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArticleAnnotationsSheet(
    annotations: List<BookmarkAnnotation>,
    articleSurface: Color,
    background: ReaderBackground,
    onNewNote: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onJump: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(AnnotationFilter.ALL) }
    val filtered = remember(annotations, filter) { annotations.filter(filter::includes) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reader_annotations), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.reader_close_annotations)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onNewNote) { Text(stringResource(R.string.reader_new_note)) }
                Box(Modifier.weight(1f))
                IconButton(onClick = onCopy, enabled = annotations.isNotEmpty()) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.reader_copy_all)) }
                IconButton(onClick = onShare, enabled = annotations.isNotEmpty()) { Icon(Icons.Outlined.Share, stringResource(R.string.reader_share_all)) }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AnnotationFilter.entries.forEachIndexed { index, item ->
                    SegmentedButton(
                        selected = filter == item,
                        onClick = { filter = item },
                        shape = SegmentedButtonDefaults.itemShape(index, AnnotationFilter.entries.size),
                    ) { Text(stringResource(when (item) {
                        AnnotationFilter.ALL -> R.string.filter_all
                        AnnotationFilter.NOTES -> R.string.reader_notes_filter
                        AnnotationFilter.HIGHLIGHTS -> R.string.reader_highlights_filter
                    })) }
                }
            }
            if (filtered.isEmpty()) {
                Text(stringResource(when (filter) {
                    AnnotationFilter.ALL -> R.string.reader_no_annotations
                    AnnotationFilter.NOTES -> R.string.reader_no_notes
                    AnnotationFilter.HIGHLIGHTS -> R.string.reader_no_highlights
                }),
                    modifier = Modifier.padding(vertical = 24.dp))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.id }) { annotation ->
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val open = if (annotation.isHighlight) onJump else onEdit
                                Column(Modifier.weight(1f).clickable { open(annotation.id) }.padding(vertical = 6.dp)) {
                                    if (annotation.isHighlight) QuoteCard(annotation, articleSurface, background)
                                    annotation.note?.let {
                                        Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                    }
                                }
                                IconButton(onClick = { onEdit(annotation.id) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.reader_edit_annotation)) }
                                IconButton(onClick = { onDelete(annotation.id) }) {
                                    Icon(Icons.Outlined.Delete, stringResource(R.string.reader_delete_annotation), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteCard(annotation: BookmarkAnnotation, articleSurface: Color, background: ReaderBackground) {
    val ink = annotation.color?.ink(articleSurface, background) ?: return
    Surface(shape = RoundedCornerShape(12.dp), color = ink.background, contentColor = ink.text) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(32.dp).clip(CircleShape).background(ink.text.copy(alpha = 0.65f)))
            Text(
                annotation.quote.orEmpty(), modifier = Modifier.padding(start = 8.dp),
                maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
