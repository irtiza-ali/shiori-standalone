package com.desarrollodroide.pagekeeper.ui.readablecontent

import com.desarrollodroide.data.website.ArticleDownloadState
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.OfflineArticleState
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ReadableContentLoadTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun installDispatcher() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun removeDispatcher() = Dispatchers.resetMain()

    @Test
    fun `a previous bookmark cannot replace the selected offline article`() = runTest(dispatcher) {
        val offline = mock<OfflineArticles>()
        val first = MutableStateFlow(OfflineArticleState("<p>First</p>", ArticleDownloadState.NONE, true))
        val second = OfflineArticleState("<p>Second</p>", ArticleDownloadState.NONE, true)
        whenever(offline.observe(1)).thenReturn(first)
        whenever(offline.observe(2)).thenReturn(flowOf(second))
        val library = mock<LocalBookmarkLibrary>()
        whenever(library.getLocalTags()).thenReturn(flowOf(emptyList()))
        whenever(library.observeBookmark(1)).thenReturn(flowOf(null))
        whenever(library.observeBookmark(2)).thenReturn(flowOf(null))
        val model = ReadableContentViewModel(offline, library)
        model.load(1)
        testScheduler.runCurrent()
        assertEquals(first.value, model.offlineArticle.value)
        model.load(1)
        assertEquals(first.value, model.offlineArticle.value)
        model.load(2)
        testScheduler.runCurrent()
        first.value = first.value.copy(html = "<p>Stale</p>")
        testScheduler.runCurrent()
        assertEquals(second, model.offlineArticle.value)
    }

    @Test
    fun `reading progress is debounced and flushed immediately when leaving`() = runTest(dispatcher) {
        val offline = mock<OfflineArticles>()
        val library = mock<LocalBookmarkLibrary>()
        whenever(library.getLocalTags()).thenReturn(flowOf(emptyList()))
        val model = ReadableContentViewModel(offline, library)
        val url = "https://example.com/article"

        model.updateReadingPosition(1, url, 0.1f)
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(300)
        model.updateReadingPosition(1, url, 0.2f)
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(500)
        testScheduler.runCurrent()
        verify(offline, never()).updateReadingPosition(1, url, 0.1f)
        verify(offline).updateReadingPosition(1, url, 0.2f)

        model.updateReadingPosition(1, url, 0.3f)
        model.flushReadingPosition(1, url)
        testScheduler.runCurrent()
        verify(offline).updateReadingPosition(1, url, 0.3f)
    }

    @Test
    fun `clearing the navigation entry saves the latest pending progress`() = runTest(dispatcher) {
        val offline = mock<OfflineArticles>()
        val library = mock<LocalBookmarkLibrary>()
        whenever(library.getLocalTags()).thenReturn(flowOf(emptyList()))
        val model = ReadableContentViewModel(offline, library)
        val store = ViewModelStore().apply { put("reader", model) }
        val url = "https://example.com/article"
        model.updateReadingPosition(1, url, 0.3f)
        model.updateReadingPosition(1, url, 0.5f)
        store.clear()
        testScheduler.runCurrent()

        verify(offline, never()).updateReadingPosition(1, url, 0.3f)
        verify(offline).updateReadingPosition(1, url, 0.5f)
    }

    @Test
    fun `a failed download enqueue reports an error without throwing`() = runTest(dispatcher) {
        val offline = mock<OfflineArticles>()
        whenever(offline.download(1)).thenThrow(IllegalStateException("WorkManager unavailable"))
        val library = mock<LocalBookmarkLibrary>()
        whenever(library.getLocalTags()).thenReturn(flowOf(emptyList()))
        val model = ReadableContentViewModel(offline, library)
        model.downloadArticle(1)
        testScheduler.runCurrent()
        assertEquals(true, model.downloadError.value)
    }
}
