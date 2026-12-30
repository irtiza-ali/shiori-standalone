package com.desarrollodroide.pagekeeper.ui.feed

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.desarrollodroide.data.repository.LibraryQuickFilter
import com.desarrollodroide.pagekeeper.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.ui.theme.ShioriTheme
import com.desarrollodroide.pagekeeper.ui.theme.keyedColors
import java.text.NumberFormat

/**
 * The library's header: how many bookmarks there are, in large type, the search field with the
 * tag filter inside it, and the tags currently applied.
 *
 * The count and its decoration collapse completely as the list scrolls, leaving the search row
 * pinned, so reading the list costs no more chrome than the old single-row bar did. On a short
 * window they are not drawn at all.
 *
 * Settings and sync are not here: they live in the floating toolbar at the bottom, and what is
 * waiting to sync has its own banner at the top of the list.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TopBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onFilterClick: () -> Unit,
    selectedTags: List<Tag>,
    onRemoveTag: (Tag) -> Unit,
    onClearTags: () -> Unit,
    showOnlyHiddenTag: Boolean,
    bookmarkCount: Int? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    showTitle: Boolean = true,
    showContinueReading: Boolean = false,
    continueReading: Boolean = false,
    onContinueReadingClick: () -> Unit = {},
    quickFilter: LibraryQuickFilter = LibraryQuickFilter.NONE,
    onQuickFilterClick: ((LibraryQuickFilter) -> Unit)? = null,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                if (showTitle) {
                    CollapsingLibraryHero(
                        bookmarkCount = bookmarkCount,
                        narrowing = libraryNarrowing(
                            tagCount = if (showOnlyHiddenTag) 0 else selectedTags.size,
                            searching = searchQuery.isNotBlank(),
                            showOnlyHiddenTag = showOnlyHiddenTag,
                        ),
                        scrollBehavior = scrollBehavior,
                    )
                }
                SearchField(
                    searchQuery = searchQuery,
                    onSearchQueryChange = onSearchQueryChange,
                    onClearSearch = onClearSearch,
                    onFilterClick = onFilterClick,
                    selectedCount = selectedTags.size,
                    showOnlyHiddenTag = showOnlyHiddenTag,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (showContinueReading || continueReading || onQuickFilterClick != null) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (showContinueReading || continueReading) {
                            FilterChip(
                                selected = continueReading,
                                onClick = onContinueReadingClick,
                                label = { Text(stringResource(R.string.library_continue_reading)) },
                            )
                        }
                        if (onQuickFilterClick != null) {
                            LibraryQuickFilter.entries.drop(1).forEach { filter ->
                                val label = when (filter) {
                                    LibraryQuickFilter.UNREAD -> R.string.library_unread
                                    LibraryQuickFilter.OFFLINE -> R.string.offline_available
                                    LibraryQuickFilter.ANNOTATED -> R.string.library_annotated
                                    LibraryQuickFilter.UNTAGGED -> R.string.library_untagged
                                    LibraryQuickFilter.NONE -> R.string.filter_all
                                }
                                FilterChip(
                                    selected = filter == quickFilter,
                                    onClick = { onQuickFilterClick(filter) },
                                    label = { Text(stringResource(label)) },
                                )
                            }
                        }
                    }
                }
                // Only what is applied, never suggestions: with two hundred tags any pick of
                // "popular" ones is close to arbitrary, and a row that changes by itself is harder
                // to trust.
                AnimatedVisibility(
                    visible = selectedTags.isNotEmpty() && !showOnlyHiddenTag,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    AppliedTagFilters(
                        tags = selectedTags,
                        onRemoveTag = onRemoveTag,
                        onClearTags = onClearTags,
                    )
                }
            }
        }
    }
}

internal enum class LibraryNarrowing(val title: Int) {
    ALL(R.string.library_title),
    SEARCH(R.string.library_search_results),
    HIDDEN(R.string.hidden_tag_single),
    FILTERED(R.string.library_filtered),
}

internal fun libraryNarrowing(tagCount: Int, searching: Boolean, showOnlyHiddenTag: Boolean): LibraryNarrowing = when {
    showOnlyHiddenTag -> LibraryNarrowing.HIDDEN
    tagCount > 0 -> LibraryNarrowing.FILTERED
    searching -> LibraryNarrowing.SEARCH
    else -> LibraryNarrowing.ALL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapsingLibraryHero(
    bookmarkCount: Int?,
    narrowing: LibraryNarrowing,
    scrollBehavior: TopAppBarScrollBehavior?,
) {
    val density = LocalDensity.current
    val expandedHeightPx = with(density) { (48.dp).toPx() }
    val state = scrollBehavior?.state
    if (state != null) {
        SideEffect {
            if (state.heightOffsetLimit != -expandedHeightPx) {
                state.heightOffsetLimit = -expandedHeightPx
            }
        }
    }
    val offsetPx = state?.heightOffset ?: 0f
    val visibleHeight: Dp = with(density) { (expandedHeightPx + offsetPx).coerceAtLeast(0f).toDp() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(visibleHeight)
            .clipToBounds(),
    ) {
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .wrapContentHeight(align = Alignment.Bottom, unbounded = true)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .graphicsLayer { alpha = 1f - (state?.collapsedFraction ?: 0f) },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(narrowing.title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            bookmarkCount?.let {
                Text(
                    text = pluralStringResource(R.plurals.library_bookmark_count, it, NumberFormat.getIntegerInstance().format(it)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun heroNumberStyle() = MaterialTheme.typography.displayLarge.copy(
    fontSize = 76.sp,
    lineHeight = 76.sp,
    fontWeight = FontWeight.Black,
    letterSpacing = (-3).sp,
)

/**
 * A real field, not a button that opens a search screen: typing filters the list underneath, which
 * is what the web does. The tag filter sits inside it, at the end, because it narrows the same
 * list the search does.
 */
@Composable
private fun SearchField(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onFilterClick: () -> Unit,
    selectedCount: Int,
    showOnlyHiddenTag: Boolean,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchLabel = stringResource(R.string.library_search)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BasicTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .padding(start = 4.dp)
                    .semantics { contentDescription = searchLabel },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // The results are already on screen, so Search only has to put the keyboard away.
                keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = searchLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            AnimatedVisibility(visible = searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onClearSearch()
                        keyboardController?.hide()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.search_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TagFilterButton(
                onClick = onFilterClick,
                selectedCount = selectedCount,
                showOnlyHiddenTag = showOnlyHiddenTag,
            )
        }
    }
}

/**
 * Opens the tag filter. Round and tonal while nothing is filtered; filled, squarer and counting the
 * tags once something is, so a filtered list never passes for the whole library.
 */
@Composable
private fun TagFilterButton(
    onClick: () -> Unit,
    selectedCount: Int,
    showOnlyHiddenTag: Boolean,
) {
    val active = selectedCount > 0 || showOnlyHiddenTag
    val description = stringResource(if (showOnlyHiddenTag) R.string.tag_filter_hidden else R.string.tag_filter)
    val corner by animateDpAsState(if (active) 12.dp else 24.dp, label = "filterCorner")
    BadgedBox(
        badge = {
            AnimatedVisibility(
                visible = selectedCount > 0 && !showOnlyHiddenTag,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
            ) {
                Badge(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                ) { Text(selectedCount.toString()) }
            }
        },
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = description },
            shape = RoundedCornerShape(corner),
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (showOnlyHiddenTag) Icons.Default.VisibilityOff else Icons.Filled.FilterList,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** The tags the list is filtered by, each removable and in its own colour, plus Clear. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppliedTagFilters(
    tags: List<Tag>,
    onRemoveTag: (Tag) -> Unit,
    onClearTags: () -> Unit,
) {
    // Wraps rather than scrolls sideways: these are only the tags the user picked, so there are
    // few, and every one of them should stay visible.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        tags.forEach { tag ->
            val colors = keyedColors(tag.name)
            InputChip(
                selected = true,
                onClick = { onRemoveTag(tag) },
                label = { Text(tag.name, fontWeight = FontWeight.Bold) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.tag_remove_filter, tag.name),
                        modifier = Modifier.size(InputChipDefaults.IconSize),
                    )
                },
                shape = RoundedCornerShape(12.dp),
                colors = InputChipDefaults.inputChipColors(
                    selectedContainerColor = colors.container,
                    selectedLabelColor = colors.content,
                    selectedTrailingIconColor = colors.content,
                ),
                border = null,
            )
        }
        if (tags.size > 1) {
            TextButton(onClick = onClearTags) { Text(stringResource(R.string.action_clear), fontWeight = FontWeight.Bold) }
        }
    }
}

/**
 * The header while bookmarks are picked: how many, set as large as the library's own count, and a
 * way out. The actions moved to a floating bar at the bottom, where the library's tools were, so
 * they sit under the thumb that is doing the picking.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SelectionTopBar(
    selectedCount: Int,
    onClose: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .height(64.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.selection_cancel))
                }
            }
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // The number rolls as bookmarks are picked and dropped, so the change is seen
                // without reading it.
                AnimatedContent(
                    targetState = selectedCount,
                    transitionSpec = {
                        val up = targetState > initialState
                        (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                            (slideOutVertically { if (up) -it else it } + fadeOut())
                    },
                    label = "selected count",
                ) { count ->
                    Text(
                        text = count.toString(),
                        style = heroNumberStyle(),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
                Text(
                    text = stringResource(R.string.selection_selected),
                    modifier = Modifier.padding(bottom = 8.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    fontSize = 24.sp,
                    letterSpacing = (-0.5).sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * The header's scroll connection, for the list to attach to itself.
 *
 * It has to be the list's nearest nested scroll parent. Further out, pull to refresh sees a pull
 * at the top of the list first and takes all of it, so the collapsed header could never expand.
 */
internal val LocalLibraryScrollConnection = staticCompositionLocalOf<NestedScrollConnection?> { null }

/** The overline and the count: top padding, one label line and one 76sp line. */
private val HeroHeight = 108.dp

/** The decorative shape behind the count, and how far it hangs off the right edge. */
private val DecorationSize = 300.dp
private val DecorationOverhang = 120.dp

@Preview(showBackground = true)
@Composable
private fun TopBarPreview() {
    ShioriTheme {
        TopBar(
            searchQuery = "",
            onSearchQueryChange = { },
            onClearSearch = { },
            onFilterClick = { },
            selectedTags = emptyList(),
            onRemoveTag = { },
            onClearTags = { },
            showOnlyHiddenTag = false,
            bookmarkCount = 1248,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TopBarFilteredPreview() {
    ShioriTheme {
        TopBar(
            searchQuery = "kotlin",
            onSearchQueryChange = { },
            onClearSearch = { },
            onFilterClick = { },
            selectedTags = listOf(
                Tag(id = 1, name = "android", selected = true, nBookmarks = 0),
                Tag(id = 2, name = "design", selected = true, nBookmarks = 0),
            ),
            onRemoveTag = { },
            onClearTags = { },
            showOnlyHiddenTag = false,
            bookmarkCount = 1248,
        )
    }
}

/** The other state of the same slot, so the two can be compared side by side in the preview pane. */
@Preview(name = "Selection bar", showBackground = true)
@Composable
private fun SelectionTopBarPreview() {
    ShioriTheme {
        SelectionTopBar(
            selectedCount = 3,
            onClose = { },
        )
    }
}
