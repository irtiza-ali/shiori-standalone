package com.desarrollodroide.pagekeeper.ui.feed

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.desarrollodroide.pagekeeper.R
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import com.desarrollodroide.pagekeeper.ui.components.DialogDismissButton
import com.desarrollodroide.pagekeeper.ui.components.DialogConfirmButton
import com.desarrollodroide.pagekeeper.ui.components.ShioriAlertDialog
import com.desarrollodroide.pagekeeper.ui.components.DialogTone
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.desarrollodroide.pagekeeper.extensions.shareText
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desarrollodroide.pagekeeper.ui.bookmarkeditor.BookmarkEditorScreen
import com.desarrollodroide.pagekeeper.ui.bookmarkeditor.BookmarkEditorType
import com.desarrollodroide.pagekeeper.ui.components.ConfirmDialog
import com.desarrollodroide.pagekeeper.ui.components.ListPaneWidth
import com.desarrollodroide.pagekeeper.ui.components.LocalFeedInListPane
import com.desarrollodroide.pagekeeper.ui.components.shouldUseTwoPanes
import kotlinx.coroutines.launch

/**
 * The feed and everything that belongs to it: its app bar, its selection mode, the sync sheet, the
 * two pane split and the editor that opens over all of it.
 *
 * All of this used to sit in the home navigation graph, some of it above the graph rather than in the
 * route that owns it. None of it was ever shared: the sheet is opened from this app bar, the
 * search query and the tag filters are this screen's, and hoisting them only meant they outlived
 * the screen — the sync sheet in particular rendered over every route in the graph and not just
 * this one.
 *
 * Navigation arrives as two callbacks rather than a NavController, so the feed does not need to
 * know the graph it is mounted in, and can be previewed and tested without one.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedRoute(
    feedViewModel: FeedViewModel,
    onAddManuallyClick: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenReadableContent: (Int) -> Unit,
    onNavigateToTags: () -> Unit = {},
    onOpenAnnotations: ((Int) -> Unit)? = null,
) {
    // Collapses the large title as the list scrolls; the search row stays put.
    val topBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val isCategoriesVisible = rememberSaveable { mutableStateOf(false) }
    val searchQuery by feedViewModel.searchQuery.collectAsState()
    val hiddenTag by feedViewModel.tagToHide.collectAsState()
    val selectedTags by feedViewModel.selectedTags.collectAsState()
    val showOnlyHiddenTag by feedViewModel.showOnlyHiddenTag.collectAsState()
    val continueReading by feedViewModel.continueReading.collectAsStateWithLifecycle()
    val quickFilter by feedViewModel.quickFilter.collectAsStateWithLifecycle()
    val librarySort by feedViewModel.librarySort.collectAsStateWithLifecycle()
    val hasInProgressArticles by feedViewModel.hasInProgressArticles.collectAsStateWithLifecycle()
    val bookmarkCount by feedViewModel.bookmarkCount.collectAsStateWithLifecycle()
    val selectedBookmarks by feedViewModel.selectedBookmarks.collectAsStateWithLifecycle()
    SelectionBackHandler(
        selectionActive = selectedBookmarks.isNotEmpty(),
        onClearSelection = { feedViewModel.clearSelection() },
    )
    val showDeleteSelectedDialog = rememberSaveable { mutableStateOf(false) }
    val showAddTagsDialog = rememberSaveable { mutableStateOf(false) }
    val showRemoveTagsDialog = rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val removableTags = selectedBookmarks.flatMap { it.tags }.distinctBy { it.id }.sortedBy { it.name }

    if (showRemoveTagsDialog.value && removableTags.isNotEmpty()) {
        RemoveSelectionTagsDialog(
            tags = removableTags,
            onDismiss = { showRemoveTagsDialog.value = false },
            onRemove = {
                feedViewModel.removeTagsFromSelection(it)
                showRemoveTagsDialog.value = false
            },
        )
    }

    if (showAddTagsDialog.value) {
        AddTagsToSelectionDialog(
            selectedCount = selectedBookmarks.size,
            onDismiss = { showAddTagsDialog.value = false },
            onConfirm = { names ->
                feedViewModel.addTagsToSelected(names)
                showAddTagsDialog.value = false
            },
        )
    }

    if (showDeleteSelectedDialog.value) {
        ConfirmDialog(
            icon = Icons.Outlined.Delete,
            tone = DialogTone.Danger,
            destructive = true,
            title = pluralStringResource(R.plurals.bookmarks_delete_title, selectedBookmarks.size, selectedBookmarks.size),
            content = stringResource(R.string.bookmarks_delete_message),
            confirmButton = stringResource(R.string.action_delete),
            dismissButton = stringResource(R.string.action_cancel),
            onConfirm = {
                feedViewModel.deleteSelected()
                showDeleteSelectedDialog.value = false
            },
            openDialog = showDeleteSelectedDialog,
        )
    }
    BoxWithConstraints {
    val editingBookmark = feedViewModel.bookmarkSelected.value
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val editorOpen = editingBookmark != null && feedViewModel.showBookmarkEditorScreen.value
    // Scrolling down slides the library's tools away; scrolling up brings them back.
    val toolbarBehavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(
        exitDirection = FloatingToolbarExitDirection.Bottom,
    )
    // Picking replaces the bar with the selection's own, which does not move. Coming back from it,
    // the library's bar shows again even if the list had pushed it away before.
    fun revealLibraryBars() {
        toolbarBehavior.state.offset = 0f
        topBarScrollBehavior.state.heightOffset = 0f
        topBarScrollBehavior.state.contentOffset = 0f
    }
    val tagIds = remember(selectedTags) { selectedTags.map { it.id } }
    LaunchedEffect(searchQuery, tagIds, showOnlyHiddenTag, hiddenTag?.id, continueReading, quickFilter, librarySort) {
        revealLibraryBars()
    }
    val picking = selectedBookmarks.isNotEmpty()
    LaunchedEffect(picking) {
        if (!picking) toolbarBehavior.state.offset = 0f
    }
    // One or the other: the library's tools, or while picking, what can be done to the picked
    // bookmarks, lifted [lift] off the bottom. The bar hides by the distance from where it sits to
    // the bottom of its parent, so each gets the whole area as its parent and the lift is an
    // offset on the bar itself. In the scaffold's button slot, or under a padding, it hid only its
    // own height and stayed half visible.
    val libraryToolbar: @Composable (lift: Dp) -> Unit = { lift ->
        AnimatedVisibility(
            visible = selectedBookmarks.isEmpty(),
            enter = fadeIn() + slideInVertically { it / 10 },
            exit = fadeOut() + slideOutVertically { it / 10 },
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                LibraryToolbar(
                    onAddClick = onAddManuallyClick,
                    onTagsClick = onNavigateToTags,
                    onSettingsClick = onNavigateToSettings,
                    modifier = Modifier.offset(y = -lift),
                    scrollBehavior = toolbarBehavior,
                )
            }
        }
        AnimatedVisibility(
            visible = selectedBookmarks.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 10 },
            exit = fadeOut() + slideOutVertically { it / 10 },
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                SelectionToolbar(
                    onAddTags = { showAddTagsDialog.value = true },
                    onDelete = { showDeleteSelectedDialog.value = true },
                    onDownloadArticles = feedViewModel::downloadSelectedArticles,
                    onRemoveTags = { showRemoveTagsDialog.value = true },
                    canRemoveTags = removableTags.isNotEmpty(),
                    onFetchDetails = feedViewModel::fetchSelectedWebsiteDetails,
                    onShare = {
                        context.shareText(selectedBookmarks.joinToString("\n") { it.url })
                    },
                    modifier = Modifier.offset(y = -lift),
                )
            }
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            // Picking takes the header over: how many are picked, and the way out. What can be
            // done to them floats at the bottom, in place of the library's tools.
            if (selectedBookmarks.isNotEmpty()) {
                SelectionTopBar(
                    selectedCount = selectedBookmarks.size,
                    onClose = { feedViewModel.clearSelection() },
                )
            } else {
                TopBar(
                    searchQuery = searchQuery,
                    onSearchQueryChange = feedViewModel::updateSearchQuery,
                    onClearSearch = feedViewModel::clearSearch,
                    onFilterClick = { isCategoriesVisible.value = !isCategoriesVisible.value },
                    selectedTags = selectedTags,
                    onRemoveTag = { tag -> feedViewModel.removeSelectedTag(tag) },
                    onClearTags = { feedViewModel.resetTags() },
                    showOnlyHiddenTag = showOnlyHiddenTag,
                    bookmarkCount = bookmarkCount,
                    scrollBehavior = topBarScrollBehavior,
                    // A landscape phone has no height to spare for a display title.
                    showTitle = maxHeight >= 560.dp,
                    showContinueReading = hasInProgressArticles,
                    continueReading = continueReading,
                    onContinueReadingClick = feedViewModel::toggleContinueReading,
                    quickFilter = quickFilter,
                    onQuickFilterClick = feedViewModel::toggleQuickFilter,
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier.padding(paddingValues).consumeWindowInsets(paddingValues).imePadding()
        ) {
          // Handed to the list itself rather than set on the scaffold. On the scaffold it came
          // after pull to refresh in the scroll chain, so at the top of the list a pull down was
          // taken as a refresh and the collapsed title never came back.
          CompositionLocalProvider(
              LocalLibraryScrollConnection provides topBarScrollBehavior.nestedScrollConnection,
              LocalToolbarScrollConnection provides toolbarBehavior,
          ) {
            FeedScreen(
                feedViewModel = feedViewModel,
                isCategoriesVisible = isCategoriesVisible,
                goToReadableContent = { onOpenReadableContent(it.id) },
                openAnnotations = onOpenAnnotations?.let { open -> { open(it.id) } },
                onCannotScroll = ::revealLibraryBars,
            )
          }
        }
    }
    // Over the scaffold rather than in its button slot, which is only as big as the bar: see
    // libraryToolbar. Under the editor, which covers the feed and its tools alike.
    if (!keyboardVisible) {
        libraryToolbar(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp)
    }
    // Over the scaffold, not inside its content. Inside, hiding the feed's app bar
    // animated the content padding away underneath the editor: it slid up to the status
    // bar over the course of the animation and then dropped back when its own app bar
    // laid out. Nothing behind it moves now, because nothing behind it is relaid out.
    // Opening it is a transition, not a state change appearing out of nowhere. The + is
    // an activity, so the system animates it in; this is a composable in the same
    // window and gets nothing for free. Reading the bookmark rather than the flag is
    // deliberate: bookmarkSelected outlives the flag, so the exit still has something
    // to draw on the way out.
    AnimatedVisibility(
        visible = editorOpen,
        enter = fadeIn(tween(220)) + slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 12 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 12 },
    ) {
        editingBookmark ?: return@AnimatedVisibility
        // Swallows taps so nothing behind it reacts, the same as when it lived in
        // the feed.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            BookmarkEditorScreen(
                // systemBars, not WindowInsets(0): the editor is no longer inside the
                // scaffold's padded content, so it has to inset itself. Its app bar
                // takes the top from this same value, and at zero it drew "Edit"
                // across the clock.
                windowInsets = WindowInsets.systemBars,
                pageTitle = stringResource(R.string.bookmark_edit_title),
                bookmarkEditorType = BookmarkEditorType.EDIT,
                bookmark = editingBookmark,
                // Saving closes it too, and does not sync. The edit is written to Room and
                // queued, and the feed is a Room pager, so the card repaints on its own.
                // Refreshing meant walking every page of the server to be told what the app
                // had just written: 334 requests to save an edit, on a library of ten thousand.
                onBack = { feedViewModel.showBookmarkEditorScreen.value = false },
            )
        }
    }
    }
}

/**
 * Asks for a comma separated list of tags to add to everything selected.
 *
 * Adding only. Removing a tag from many bookmarks at once is not something the web offers either,
 * and doing it by accident across a selection would be hard to undo.
 */
@Composable
private fun AddTagsToSelectionDialog(
    selectedCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val names = text.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    ShioriAlertDialog(
        onDismissRequest = onDismiss,
        icon = Icons.Outlined.Sell,
        title = stringResource(R.string.tags_add),
        text = {
            Column {
                Text(
                    text = pluralStringResource(R.plurals.tags_add_selection, selectedCount, selectedCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.tags_title)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (names.isNotEmpty()) onConfirm(names) }),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            DialogConfirmButton(text = stringResource(R.string.action_add), onClick = { onConfirm(names) }, enabled = names.isNotEmpty())
        },
        dismissButton = { DialogDismissButton(text = stringResource(R.string.action_cancel), onClick = onDismiss) },
    )
}
