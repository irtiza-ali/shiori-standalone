package com.desarrollodroide.pagekeeper.ui.readablecontent

import com.desarrollodroide.data.website.ArticleDownloadState
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.OfflineArticleState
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
        val model = ReadableContentViewModel(offline)
        model.load(1)
        testScheduler.runCurrent()
        assertEquals(first.value, model.offlineArticle.value)
        model.load(2)
        testScheduler.runCurrent()
        first.value = first.value.copy(html = "<p>Stale</p>")
        testScheduler.runCurrent()
        assertEquals(second, model.offlineArticle.value)
    }
}
