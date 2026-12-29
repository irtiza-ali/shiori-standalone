package com.desarrollodroide.pagekeeper.ui.bookmarkeditor

import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.never
import org.mockito.kotlin.whenever
import kotlin.test.assertSame
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AutoAddBookmarkTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun installDispatcher() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun removeDispatcher() = Dispatchers.resetMain()

    @Test
    fun `recreating the share activity reuses the pending save`() = runTest(dispatcher) {
        val library = mock<LocalBookmarkLibrary>()
        whenever(library.getLocalTags()).thenReturn(flowOf(emptyList()))
        val preferences = mock<SettingsPreferenceDataSource>()
        whenever(preferences.autoAddBookmarkFlow).thenReturn(flowOf(true))
        val model = BookmarkViewModel(library, preferences)
        model.awaitDefaults()
        assertTrue(model.autoAddBookmark)
        val save = model.autoAddBookmark("https://example.com", "Example")
        assertSame(save, model.autoAddBookmark("https://example.com", "Example"))
        assertTrue(save.await())
        verify(library).add(any())
    }
    @Test
    fun `plain shared text is never auto saved`() = runTest(dispatcher) {
        val library = mock<LocalBookmarkLibrary>()
        whenever(library.getLocalTags()).thenReturn(flowOf(emptyList()))
        val preferences = mock<SettingsPreferenceDataSource>()
        whenever(preferences.autoAddBookmarkFlow).thenReturn(flowOf(true))
        val model = BookmarkViewModel(library, preferences)
        model.awaitDefaults()
        assertFalse(model.autoAddBookmark("some random note", "Note").await())
        assertFalse(model.autoAddBookmark("word", "Note").await())
        verify(library, never()).add(any())
    }
}
