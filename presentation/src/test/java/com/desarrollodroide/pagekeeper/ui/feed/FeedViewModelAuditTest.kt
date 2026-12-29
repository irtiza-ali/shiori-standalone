package com.desarrollodroide.pagekeeper.ui.feed

import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class FeedViewModelAuditTest {
    private val dispatcher = StandardTestDispatcher()
    private val library = mock<LocalBookmarkLibrary>()
    private val preferences = mock<SettingsPreferenceDataSource>()

    @BeforeEach
    fun setup() {
        Dispatchers.setMain(dispatcher)
        whenever(library.getLocalTags()).thenReturn(flowOf(listOf(Tag(7, "Saved"))))
        whenever(preferences.hideTagFlow).thenReturn(flowOf(null))
        whenever(preferences.compactViewFlow).thenReturn(flowOf(false))
        whenever(preferences.selectedCategoriesFlow).thenReturn(flowOf(emptyList()))
    }

    @AfterEach
    fun teardown() = Dispatchers.resetMain()

    @Test
    fun `deleting one bookmark removes only that bookmark from selection`() = runTest(dispatcher) {
        val feed = FeedViewModel(library, preferences)
        val removed = Bookmark.mock().copy(id = 1)
        val kept = Bookmark.mock().copy(id = 2)
        feed.toggleSelection(removed)
        feed.toggleSelection(kept)
        feed.deleteLocalBookmark(removed)
        testScheduler.runCurrent()

        verify(library).delete(removed.id)
        assertEquals(listOf(kept), feed.selectedBookmarks.value)
    }

    @Test
    fun `the first feed count waits for saved tag filters`() = runTest(dispatcher) {
        val savedSelection = MutableSharedFlow<List<String>>(replay = 1)
        whenever(preferences.selectedCategoriesFlow).thenReturn(savedSelection)
        whenever(library.countBookmarks(listOf(7), "", false, null, false)).thenReturn(flowOf(1))
        val feed = FeedViewModel(library, preferences)
        backgroundScope.launch { feed.bookmarkCount.collect {} }
        testScheduler.runCurrent()
        verify(library).getLocalTags()
        verifyNoMoreInteractions(library)

        savedSelection.emit(listOf("7"))
        testScheduler.runCurrent()
        verify(library).countBookmarks(listOf(7), "", false, null, false)
        assertEquals(1, feed.bookmarkCount.value)
    }
}
