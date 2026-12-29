package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
    onBack: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    modifier: Modifier = Modifier,
    readerStyle: ReaderStyle = ReaderStyle(),
    styleMaxHeight: Dp = 320.dp,
    onReaderStyle: ((ReaderStyle) -> ReaderStyle) -> Unit = {},
    annotationCount: Int = 0,
    onAnnotations: (() -> Unit)? = null,
) {
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showFonts by rememberSaveable { mutableStateOf(false) }
    fun closeSearch() {
        showSearch = false
        search.updateQuery("")
    }
    LaunchedEffect(visible) {
        if (!visible) {
            showFonts = false
            closeSearch()
        }
    }
    BackHandler(enabled = visible && (showFonts || showSearch)) {
        if (showFonts) showFonts = false else closeSearch()
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
        modifier = modifier,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showSearch) ReaderSearchBar(search, ::closeSearch)
            AnimatedVisibility(
                visible = showFonts,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                ReaderStyleCard(
                    style = readerStyle,
                    fontSize = fontSize,
                    maxHeight = styleMaxHeight,
                    onFontSize = onFontSize,
                    onStyleChange = onReaderStyle,
                    onClose = { showFonts = false },
                )
            }
            if (!showSearch && !showFonts) {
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
            }
            HorizontalFloatingToolbar(
                expanded = true,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    ReaderAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onBack)
                    if (onAnnotations != null) {
                        IconButton(
                            onClick = {
                                closeSearch()
                                showFonts = false
                                onAnnotations()
                            },
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(44.dp),
                        ) {
                            BadgedBox(badge = {
                                if (annotationCount > 0) Badge { Text(annotationCount.toString()) }
                            }) {
                                Icon(Icons.Outlined.EditNote, stringResource(R.string.reader_annotations))
                            }
                        }
                    }
                    ReaderAction(Icons.Outlined.Sell, stringResource(R.string.reader_manage_tags), onTags)
                    ReaderAction(Icons.Filled.Search, stringResource(R.string.reader_search_action)) {
                        if (showSearch) closeSearch() else {
                            showFonts = false
                            showSearch = true
                        }
                    }
                    ReaderAction(Icons.Filled.FormatSize, stringResource(R.string.reader_style)) {
                        closeSearch()
                        showFonts = !showFonts
                    }
                    ReaderAction(Icons.Outlined.Share, stringResource(R.string.reader_share_link), onShare)
                    ReaderAction(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.reader_open_original_browser), onOpenOriginal)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReaderAction(icon: ImageVector, label: String, action: () -> Unit) {
    IconButton(onClick = action, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(44.dp)) {
        Icon(icon, label)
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
