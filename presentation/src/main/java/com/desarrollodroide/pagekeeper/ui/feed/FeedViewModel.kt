package com.desarrollodroide.pagekeeper.ui.feed

import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.pagekeeper.ui.components.UiState
import com.desarrollodroide.pagekeeper.ui.components.error
import com.desarrollodroide.pagekeeper.ui.components.idle
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.desarrollodroide.common.result.Result
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException
import androidx.paging.cachedIn
import androidx.paging.PagingData
import com.desarrollodroide.data.repository.LibraryQuickFilter
import com.desarrollodroide.data.repository.LibrarySort
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.website.WebsiteFailure
import com.desarrollodroide.pagekeeper.ui.components.success
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

class FeedViewModel(
    private val localLibrary: LocalBookmarkLibrary,
    private val settingsPreferenceDataSource: SettingsPreferenceDataSource,
) : ViewModel() {
    private val _bookmarksUiState = MutableStateFlow(UiState<List<Bookmark>>(idle = true))
    val bookmarksUiState = _bookmarksUiState.asStateFlow()
    private val _tagsState = MutableStateFlow(UiState<List<Tag>>(idle = true))
    val tagsState = _tagsState.asStateFlow()
    private val _selectedBookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val selectedBookmarks = _selectedBookmarks.asStateFlow()
    val showBookmarkEditorScreen = mutableStateOf(false)
    val showDeleteConfirmationDialog = mutableStateOf(false)
    val bookmarkSelected = mutableStateOf<Bookmark?>(null)
    val bookmarkToDelete = mutableStateOf<Bookmark?>(null)
    val showOnlyHiddenTag = MutableStateFlow(false)
    val selectedOptionIndex = mutableStateOf(0)

    // The app bar's field writes straight into this and the feed below it re-queries, the way the
    // web does it. There is no separate search screen any more.
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSearch() {
        _searchQuery.value = ""
    }

    /**
     * Waits for a pause in typing before re-querying, but clears immediately.
     *
     * A uniform debounce would leave the filtered feed on screen for another second after the
     * field is emptied, which reads as the clear button having missed.
     */
    @OptIn(FlowPreview::class)
    private val debouncedQuery = _searchQuery
        .debounce { query -> if (query.isEmpty()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()
    private val compactPreference = settingsPreferenceDataSource.compactViewFlow
        .distinctUntilChanged().shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    val compactView: StateFlow<Boolean> = compactPreference
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val hiddenTagPreference = combine(
        settingsPreferenceDataSource.hideTagFlow, _tagsState,
    ) { hidden, state ->
        val tags = state.data
        if (tags != null) tags.firstOrNull { it.id == hidden?.id }
        else hidden
    }.onEach { if (it == null) resetHiddenTagView() }
        .distinctUntilChanged().shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    val tagToHide: StateFlow<Tag?> = hiddenTagPreference
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val resolvedSelectedTags = combine(
        settingsPreferenceDataSource.selectedCategoriesFlow,
        _tagsState,
    ) { selectedIds, state ->
        if (selectedIds.isEmpty()) emptyList()
        else state.data?.filter { it.id.toString() in selectedIds }
    }.filterNotNull().distinctUntilChanged().shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    val selectedTags: StateFlow<List<Tag>> = resolvedSelectedTags
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val continueReading = MutableStateFlow(false)
    val quickFilter = MutableStateFlow(LibraryQuickFilter.NONE)
    val librarySort = MutableStateFlow(LibrarySort.NEWEST)

    fun toggleContinueReading() {
        quickFilter.value = LibraryQuickFilter.NONE
        continueReading.value = !continueReading.value
    }

    fun toggleQuickFilter(filter: LibraryQuickFilter) {
        continueReading.value = false
        quickFilter.value = if (quickFilter.value == filter) LibraryQuickFilter.NONE else filter
    }

    val hasInProgressArticles = hiddenTagPreference.flatMapLatest { hidden ->
        localLibrary.countBookmarks(emptyList(), "", false, hidden?.id, continueReading = true)
    }.map { it > 0 }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val feedFilter = combine(
        resolvedSelectedTags.map { tags -> tags.map { it.id }.sorted() }.distinctUntilChanged(),
        showOnlyHiddenTag,
        hiddenTagPreference.map { it?.id }.distinctUntilChanged(),
        debouncedQuery,
        continueReading,
    ) { tagIds, showOnlyHidden, hiddenTagId, query, inProgress ->
        val onlyHidden = showOnlyHidden && hiddenTagId != null
        FeedFilter(if (onlyHidden) emptyList() else tagIds, onlyHidden, hiddenTagId, query, inProgress)
    }.combine(quickFilter) { filter, status -> filter.copy(quickFilter = status) }
        .distinctUntilChanged().shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    val bookmarkCount: StateFlow<Int?> = feedFilter.flatMapLatest { filter ->
        localLibrary.countBookmarks(
            tagIds = filter.tagIds,
            searchText = filter.searchText,
            showOnlyHiddenTag = filter.showOnlyHidden,
            hiddenTagId = filter.hiddenTagId,
            continueReading = filter.continueReading,
            quickFilter = filter.quickFilter,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val bookmarksState: Flow<PagingData<Bookmark>> = combine(feedFilter, compactPreference, librarySort, ::Triple)
        .flatMapLatest { (filter, compact, sort) ->
            localLibrary.getLocalPagingBookmarks(
                tagIds = filter.tagIds,
                searchText = filter.searchText,
                showOnlyHiddenTag = filter.showOnlyHidden,
                hiddenTagId = filter.hiddenTagId,
                continueReading = filter.continueReading,
                includeAnnotationCount = !compact,
                quickFilter = filter.quickFilter,
                sort = sort,
            )
        }.cachedIn(viewModelScope)

    init {
        viewModelScope.launch {
            localLibrary.getLocalTags().distinctUntilChanged().collect { _tagsState.success(it) }
        }
    }

    private val websiteDetailsRequests = mutableSetOf<Int>()
    private val websiteDetailsMessages = Channel<FeedNotice>(Channel.BUFFERED)
    internal val websiteDetailsNotifications = websiteDetailsMessages.receiveAsFlow()

    private suspend fun sendNotice(message: String) = websiteDetailsMessages.send(FeedNotice.Text(message))

    fun fetchWebsiteDetails(bookmark: Bookmark) {
        if (!websiteDetailsRequests.add(bookmark.id)) return
        viewModelScope.launch {
            try {
                val outcome = localLibrary.fetchWebsiteDetails(bookmark.id)
                if (outcome == null) {
                    sendNotice("Automatic details are available for HTTPS links")
                } else {
                    sendNotice("Website details queued")
                    val failure = outcome.first()
                    if (failure == null) sendNotice("Website details fetched")
                    else websiteDetailsMessages.send(FeedNotice.WebsiteFailed(failure))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not queue website details", e)
                sendNotice("Could not queue website details")
            } finally {
                websiteDetailsRequests.remove(bookmark.id)
            }
        }
    }

    fun clearError() {
        _bookmarksUiState.value = _bookmarksUiState.value.copy(error = null)
    }

    fun toggleSelection(bookmark: Bookmark) {
        _selectedBookmarks.update { current ->
            if (current.any { it.id == bookmark.id }) {
                current.filterNot { it.id == bookmark.id }
            } else {
                current + bookmark
            }
        }
    }

    fun clearSelection() {
        _selectedBookmarks.value = emptyList()
    }

    fun addTagsToSelected(tagNames: List<String>) {
        val selected = _selectedBookmarks.value
        if (selected.isEmpty() || tagNames.isEmpty()) return
        clearSelection()
        viewModelScope.launch {
            try {
                localLibrary.tagBookmarks(selected.map { it.id }, tagNames)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not add tags", e)
                _selectedBookmarks.update { current -> (current + selected).distinctBy { it.id } }
                _bookmarksUiState.error(errorMessage = "Could not add tags")
            }
        }
    }

    fun downloadSelectedArticles() = runOnSelection("Could not queue offline copies") { ids ->
        val count = localLibrary.queueSelectedArticles(ids)
        if (count == 0) "No supported links selected" else "Offline copies queued for $count bookmarks"
    }

    fun fetchSelectedWebsiteDetails() = runOnSelection("Could not queue website details") { ids ->
        val count = localLibrary.queueSelectedWebsiteDetails(ids)
        if (count == 0) "No supported links selected" else "Website details queued for $count bookmarks"
    }

    fun removeTagsFromSelection(tagIds: Set<Int>) = runOnSelection("Could not remove tags") { ids ->
        localLibrary.removeTagsFromBookmarks(ids, tagIds)
        "Tags removed from selected bookmarks"
    }

    private fun runOnSelection(failure: String, action: suspend (List<Int>) -> String) {
        val ids = _selectedBookmarks.value.map { it.id }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            try {
                sendNotice(action(ids))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, failure, e)
                sendNotice(failure)
            }
        }
        clearSelection()
    }

    fun deleteSelected() {
        val selected = _selectedBookmarks.value
        clearSelection()
        if (selected.isNotEmpty()) deleteFromStandaloneLibrary { localLibrary.delete(selected.map { it.id }) }
    }

    private fun deleteFromStandaloneLibrary(delete: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                delete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not delete bookmarks", e)
                _bookmarksUiState.error(errorMessage = "Could not delete bookmarks")
            }
        }
    }

    fun deleteLocalBookmark(bookmark: Bookmark) =
        deleteFromStandaloneLibrary {
            localLibrary.delete(bookmark.id)
            _selectedBookmarks.update { selected -> selected.filterNot { it.id == bookmark.id } }
        }

    fun addSelectedTag(tag: Tag) {
        viewModelScope.launch {
            val currentTags = selectedTags.value
            if (tag !in currentTags) {
                settingsPreferenceDataSource.addSelectedCategory(tag)
            }
        }
    }

    fun removeSelectedTag(tag: Tag) {
        viewModelScope.launch {
            settingsPreferenceDataSource.removeSelectedCategory(tag)
        }
    }

    /**
     * The library narrowed to this one tag, whatever was applied before. What tapping a tag means,
     * in the Tags screen and on a card.
     *
     * Writes the selection outright rather than going through [addSelectedTag]: that one reads
     * [selectedTags], which is not being collected while the Tags screen is up, and so can be stale.
     * The hidden-tag view ignores the selection, so it is turned off too.
     */
    fun showOnlyTag(tag: Tag) {
        resetHiddenTagView()
        viewModelScope.launch {
            settingsPreferenceDataSource.setSelectedCategories(listOf(tag.id.toString()))
        }
    }

    /** Back to the whole library: no search, no tags, out of the hidden tag view. */
    fun clearFilters() {
        continueReading.value = false
        quickFilter.value = LibraryQuickFilter.NONE
        clearSearch()
        resetHiddenTagView()
        resetTags()
    }

    private fun resetHiddenTagView() {
        showOnlyHiddenTag.value = false
        selectedOptionIndex.value = 0
    }

    fun resetTags() {
        viewModelScope.launch {
            settingsPreferenceDataSource.setSelectedCategories(emptyList())
        }
    }

    private companion object {
        const val TAG = "FeedViewModel"
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}

private data class FeedFilter(
    val tagIds: List<Int>,
    val showOnlyHidden: Boolean,
    val hiddenTagId: Int?,
    val searchText: String,
    val continueReading: Boolean,
    val quickFilter: LibraryQuickFilter = LibraryQuickFilter.NONE,
)


internal sealed interface FeedNotice {
    data class Text(val message: String) : FeedNotice
    data class WebsiteFailed(val failure: WebsiteFailure) : FeedNotice
}
