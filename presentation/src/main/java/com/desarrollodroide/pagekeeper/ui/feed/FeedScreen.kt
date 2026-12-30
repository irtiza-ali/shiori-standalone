package com.desarrollodroide.pagekeeper.ui.feed

import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Delete
import com.desarrollodroide.pagekeeper.ui.components.DialogTone
import android.media.MediaScannerConnection
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.desarrollodroide.data.helpers.BookmarkViewType
import com.desarrollodroide.data.repository.LibraryQuickFilter
import com.desarrollodroide.pagekeeper.extensions.shareText
import com.desarrollodroide.pagekeeper.ui.readablecontent.websiteFailureMessage
import com.desarrollodroide.pagekeeper.ui.components.ConfirmDialog
import com.desarrollodroide.pagekeeper.ui.components.InfiniteProgressDialog
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    feedViewModel: FeedViewModel,
    goToReadableContent: (Bookmark) -> Unit,
    isCategoriesVisible: MutableState<Boolean>,
    onCannotScroll: () -> Unit = {},
    openAnnotations: ((Bookmark) -> Unit)? = null,
) {
    val context = LocalContext.current
    LaunchedEffect(feedViewModel, context) {
        feedViewModel.websiteDetailsNotifications.collect { notice ->
            val message = when (notice) {
                is FeedNotice.Text -> notice.message
                is FeedNotice.WebsiteFailed -> context.websiteFailureMessage(notice.failure, offlineArticle = false)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    val tagsState by feedViewModel.tagsState.collectAsState()
    val tagToHide by feedViewModel.tagToHide.collectAsState()
    val showOnlyHiddenTag by feedViewModel.showOnlyHiddenTag.collectAsState()
    val searchQuery by feedViewModel.searchQuery.collectAsState()
    val selectedTags by feedViewModel.selectedTags.collectAsState()
    // An empty list under a search or a filter means nothing matched, not that there is nothing.
    val continueReading by feedViewModel.continueReading.collectAsState()
    val quickFilter by feedViewModel.quickFilter.collectAsState()
    val librarySort by feedViewModel.librarySort.collectAsState()
    val isFiltered = searchQuery.isNotBlank() || selectedTags.isNotEmpty() || showOnlyHiddenTag ||
        continueReading || quickFilter != LibraryQuickFilter.NONE

    val bookmarksPagingItems: LazyPagingItems<Bookmark> =
        feedViewModel.bookmarksState.collectAsLazyPagingItems()

    val bookmarksUiState = feedViewModel.bookmarksUiState.collectAsState().value
    val isCompactView by feedViewModel.compactView.collectAsState()

    val sheetStateCategories = rememberModalBottomSheetState(
        skipPartiallyExpanded = false
    )

    val selectedBookmarks by feedViewModel.selectedBookmarks.collectAsStateWithLifecycle()


    val actions = remember(feedViewModel, bookmarksPagingItems, context, goToReadableContent, openAnnotations) {
        FeedActions(
            onToggleSelection = feedViewModel::toggleSelection,
            onBookmarkSelect = goToReadableContent,
            onOpenAnnotations = openAnnotations,
            onRefreshFeed = { bookmarksPagingItems.refresh() },
            onEditBookmark = { bookmark ->
                feedViewModel.bookmarkSelected.value = bookmark
                feedViewModel.showBookmarkEditorScreen.value = true
            },
            onDeleteBookmark = { bookmark ->
                feedViewModel.bookmarkToDelete.value = bookmark
                feedViewModel.showDeleteConfirmationDialog.value = true
            },
            onShareBookmark = { context.shareText(it.url) },
            onFetchDetails = feedViewModel::fetchWebsiteDetails,
            onClickTag = feedViewModel::showOnlyTag,
        )
    }

    FeedView(
        actions = actions,
        viewType = if (isCompactView) BookmarkViewType.SMALL else BookmarkViewType.FULL,
        bookmarksPagingItems = bookmarksPagingItems,
        selectedIds = selectedBookmarks.map { it.id }.toSet(),
        tagToHide = tagToHide,
        showOnlyHiddenTag = showOnlyHiddenTag,
        isFiltered = isFiltered,
        onClearFilters = feedViewModel::clearFilters,
        onCannotScroll = onCannotScroll,
    )
    if (feedViewModel.showDeleteConfirmationDialog.value && feedViewModel.bookmarkToDelete.value != null) {
        ConfirmDialog(
            icon = Icons.Outlined.Delete,
            tone = DialogTone.Danger,
            destructive = true,
            title = stringResource(R.string.bookmark_delete_title),
            content = stringResource(R.string.bookmark_delete_message),
            confirmButton = stringResource(R.string.action_delete),
            dismissButton = stringResource(R.string.action_cancel),
            onConfirm = {
                feedViewModel.bookmarkToDelete.value?.let {
                    feedViewModel.deleteLocalBookmark(it)
                    feedViewModel.showDeleteConfirmationDialog.value = false
                }
            },
            openDialog = feedViewModel.showDeleteConfirmationDialog,
            properties = DialogProperties(
                dismissOnClickOutside = true,
                dismissOnBackPress = true
            )
        )
    }
    FeedErrorDialog(error = bookmarksUiState.error, onAccept = feedViewModel::clearError)

    if (isCategoriesVisible.value) {
        val scope = rememberCoroutineScope()
        ModalBottomSheet(
            shape = BottomSheetDefaults.ExpandedShape,
            onDismissRequest = {
                isCategoriesVisible.value = false
            },
            sheetState = sheetStateCategories,
        ) {
            val selectedTags by feedViewModel.selectedTags.collectAsState()
            CategoriesView(
                onDismiss = {
                    scope.launch {
                        sheetStateCategories.hide()
                        isCategoriesVisible.value = false
                    }
                },
                uniqueCategories = tagsState.data ?: emptyList(),
                librarySort = librarySort,
                onLibrarySort = { feedViewModel.librarySort.value = it },
                tagToHide = tagToHide,
                onFilterHiddenTag = { value ->
                    feedViewModel.showOnlyHiddenTag.value = value
                },
                selectedOptionIndex = feedViewModel.selectedOptionIndex.value,
                onSelectedOptionIndexChanged = { newIndex ->
                    feedViewModel.selectedOptionIndex.value = newIndex
                },
                selectedTags = selectedTags,
                onCategoryDeselected = { tag ->
                    feedViewModel.removeSelectedTag(tag)
                },
                onCategorySelected = { tag ->
                    feedViewModel.addSelectedTag(tag)
                },
                onResetAll = {
                    feedViewModel.resetTags()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FeedView(
    actions: FeedActions,
    viewType: BookmarkViewType,
    bookmarksPagingItems: LazyPagingItems<Bookmark>,
    tagToHide: Tag?,
    showOnlyHiddenTag: Boolean,
    selectedIds: Set<Int> = emptySet(),
    isFiltered: Boolean = false,
    onClearFilters: () -> Unit = {},
    onCannotScroll: () -> Unit = {},
) {
    // itemCount alone is not enough to decide the screen is empty. On a cold start the pager has
    // not emitted yet, so the count is 0 while the first load is still running, and the feed used
    // to greet every launch with "No bookmarks yet" and a Refresh button before the rows appeared.
    val isLoadingFirstPage = bookmarksPagingItems.loadState.refresh is LoadState.Loading

    if (bookmarksPagingItems.itemCount > 0) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(rememberNestedScrollInteropConnection()),
            ) {
                FeedContent(
                    actions = actions,
                    viewType = viewType,
                    bookmarksPagingItems = bookmarksPagingItems,
                    tagToHide = tagToHide,
                    showOnlyHiddenTag = showOnlyHiddenTag,
                    selectedIds = selectedIds,
                    onCannotScroll = onCannotScroll,
                )
            }
        }
    } else if (isLoadingFirstPage) {
        Box(modifier = Modifier.fillMaxSize()) {
            ContainedLoadingIndicator(modifier = Modifier.align(Alignment.Center))
        }
    } else {
        LaunchedEffect(Unit) { onCannotScroll() }
        EmptyView(actions = actions, isFiltered = isFiltered, onClearFilters = onClearFilters)
    }
}

@Composable
private fun EmptyView(actions: FeedActions, isFiltered: Boolean, onClearFilters: () -> Unit) {
    // Centred in what is left under the header and above the floating toolbar, and scrollable for
    // when that is not much: a phone on its side, or the keyboard up during a search.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 16.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (isFiltered) {
            NoMatchesView(onClearFilters = onClearFilters)
        } else {
            NoContentView(canAdd = actions.onEditBookmark != null, onRefresh = actions.onRefreshFeed)
        }
    }
}

data class FeedActions(
    val onBookmarkSelect: (Bookmark) -> Unit,
    val onRefreshFeed: () -> Unit,
    /** Edit, delete and update are null when the account cannot, and then nothing offers them. */
    val onEditBookmark: ((Bookmark) -> Unit)?,
    val onDeleteBookmark: ((Bookmark) -> Unit)?,
    val onShareBookmark: (Bookmark) -> Unit,
    val onFetchDetails: ((Bookmark) -> Unit)?,
    val onToggleSelection: (Bookmark) -> Unit = {},
    /** Re-fetch one bookmark rather than the whole library; the pending banner's action. */
    /** A tag on a card: the library narrowed to it. */
    val onClickTag: (Tag) -> Unit = {},
    val onOpenAnnotations: ((Bookmark) -> Unit)? = null,
)