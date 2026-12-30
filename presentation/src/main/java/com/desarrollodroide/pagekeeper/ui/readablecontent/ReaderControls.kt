package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.ReaderStyle
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import java.text.NumberFormat

private enum class ReaderPanel { TOOLS, FIND, STYLE }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderControls(
    visible: Boolean,
    bookmark: Bookmark,
    progress: () -> Float,
    fontSize: ReaderFontSize,
    search: ReaderSearch,
    onFontSize: (ReaderFontSize) -> Unit,
    onTags: () -> Unit,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    modifier: Modifier = Modifier,
    readerStyle: ReaderStyle = ReaderStyle(),
    styleMaxHeight: Dp = 320.dp,
    onReaderStyle: ((ReaderStyle) -> ReaderStyle) -> Unit = {},
    annotationCount: Int = 0,
    onAnnotations: (() -> Unit)? = null,
) {
    var panel by rememberSaveable { mutableStateOf(ReaderPanel.TOOLS) }
    fun closePanel() {
        panel = ReaderPanel.TOOLS
        search.updateQuery("")
    }
    LaunchedEffect(visible) {
        if (!visible) closePanel()
    }
    BackHandler(enabled = visible && panel != ReaderPanel.TOOLS, onBack = ::closePanel)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = ExitTransition.None,
        modifier = modifier,
    ) {
        when (panel) {
            ReaderPanel.FIND -> ReaderSearchBar(search, ::closePanel)
            ReaderPanel.STYLE -> ReaderStyleCard(
                style = readerStyle,
                fontSize = fontSize,
                maxHeight = styleMaxHeight,
                onFontSize = onFontSize,
                onStyleChange = onReaderStyle,
                onClose = ::closePanel,
            )
            ReaderPanel.TOOLS -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val time = readingTimeLabel(bookmark.wordCount, progress())
                if (time != null) {
                    Surface(shape = CircleShape, tonalElevation = 6.dp) {
                        Text(
                            pluralStringResource(R.plurals.reader_word_count_time, bookmark.wordCount, NumberFormat.getIntegerInstance().format(bookmark.wordCount), time),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalFloatingToolbar(
                    expanded = true,
                    colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                ) {
                    ReaderAction(Icons.Filled.Search, stringResource(R.string.reader_search_action)) {
                        panel = ReaderPanel.FIND
                    }
                    ReaderAction(Icons.Filled.FormatSize, stringResource(R.string.reader_style)) {
                        panel = ReaderPanel.STYLE
                    }
                    if (onAnnotations != null) {
                        IconButton(
                            onClick = onAnnotations,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(48.dp),
                        ) {
                            BadgedBox(badge = {
                                if (annotationCount > 0) Badge { Text(annotationCount.toString()) }
                            }) {
                                Icon(Icons.Outlined.EditNote, stringResource(R.string.reader_annotations))
                            }
                        }
                    }
                    ReaderMoreMenu(onTags, onShare, onOpenOriginal, onDismiss)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReaderAction(icon: ImageVector, label: String, action: () -> Unit) {
    IconButton(onClick = action, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
        Icon(icon, label)
    }
}

@Composable
private fun ReaderMoreMenu(
    onTags: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    onDismiss: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ReaderAction(Icons.Filled.MoreVert, stringResource(R.string.reader_more_actions)) { expanded = true }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                onDismiss()
            },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.reader_manage_tags)) },
                leadingIcon = { Icon(Icons.Outlined.Sell, contentDescription = null) },
                onClick = {
                    expanded = false
                    onTags()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.reader_share_link)) },
                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                onClick = {
                    expanded = false
                    onShare()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.reader_open_original_browser)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = {
                    expanded = false
                    onOpenOriginal()
                },
            )
        }
    }
}

@Composable
private fun ReaderSearchBar(search: ReaderSearch, onClose: () -> Unit) {
    Surface(shape = CircleShape, tonalElevation = 6.dp, modifier = Modifier.widthIn(max = 440.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = search.query,
                onValueChange = search::updateQuery,
                label = { Text(stringResource(R.string.reader_find)) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = CircleShape,
            )
            if (search.query.isNotBlank()) {
                Text(
                    if (search.matchCount > 0) stringResource(R.string.reader_match_position, search.activeMatch, search.matchCount) else stringResource(R.string.reader_no_matches),
                    modifier = Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            IconButton(onClick = { search.move?.invoke(false) }, enabled = search.matchCount > 0) {
                Icon(Icons.Filled.ExpandLess, stringResource(R.string.reader_previous_match))
            }
            IconButton(onClick = { search.move?.invoke(true) }, enabled = search.matchCount > 0) {
                Icon(Icons.Filled.ExpandMore, stringResource(R.string.reader_next_match))
            }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.reader_close_search)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderTagsDialog(
    current: List<Tag>,
    libraryTags: List<Tag>,
    hasError: Boolean,
    onAdd: (String) -> Unit,
    onRemove: (Int) -> Unit,
    onClose: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val assigned = current.mapTo(mutableSetOf()) { it.id }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.reader_manage_tags)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (current.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        current.forEach { tag ->
                            InputChip(
                                selected = false,
                                onClick = { onRemove(tag.id) },
                                label = { Text(tag.name) },
                                trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.tag_remove_named, tag.name), Modifier.size(16.dp)) },
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.tag_new)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    TextButton(
                        enabled = name.isNotBlank(),
                        onClick = {
                            onAdd(name)
                            name = ""
                        },
                    ) { Text(stringResource(R.string.action_add)) }
                }
                val unassigned = libraryTags.filterNot { it.id in assigned }
                if (unassigned.isNotEmpty()) {
                    Text(stringResource(R.string.reader_library_tags), style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        unassigned.forEach { tag ->
                            FilterChip(selected = false, onClick = { onAdd(tag.name) }, label = { Text(tag.name) })
                        }
                    }
                }
                if (hasError) Text(stringResource(R.string.reader_tags_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_done)) } },
    )
}
