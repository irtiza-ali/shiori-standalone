package com.desarrollodroide.pagekeeper.ui.settings

import androidx.compose.runtime.mutableStateOf
import coil3.ImageLoader
import com.desarrollodroide.common.result.Result
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.pagekeeper.R
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.helpers.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify

/**
 * "Hide tag" puts a spinner up while the tags load, and that dialog cannot be dismissed.
 *
 * The error branch used to only log, so when the server could not be reached the state stayed
 * loading for good and the only way out was to kill the app. Seen on a device with the server
 * unreachable. Hiding a tag is a local setting, so the tags already stored on the device are
 * enough to offer when the refresh fails.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelHideTagTest {

    private val dispatcher = StandardTestDispatcher()

    private val preferences: SettingsPreferenceDataSource = mock<SettingsPreferenceDataSource>().stub {
        onBlocking { getThemeMode() } doReturn ThemeMode.AUTO
        onBlocking { getUseDynamicColors() } doReturn false
        on { compactViewFlow } doReturn flowOf(false)
        on { useTwoPaneLayoutFlow } doReturn flowOf(false)
        on { autoAddBookmarkFlow } doReturn flowOf(false)
        on { hideTagFlow } doReturn flowOf(null)
    }

    private val themeManager: ThemeManager = object : ThemeManager {
        override var themeMode = mutableStateOf(ThemeMode.AUTO)
        override var useDynamicColors = mutableStateOf(false)
    }

    private val library = mock<LocalBookmarkLibrary>()
    private val storedTags = listOf(Tag(1, "kotlin"), Tag(2, "android"))

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        library: LocalBookmarkLibrary = this.library,
        articles: OfflineArticles = mock<OfflineArticles>().stub { on { storedBytes } doReturn flowOf(0L) },
    ) = SettingsViewModel(preferences, themeManager, mock<ImageLoader>(), articles, library)

    @Test
    fun `loading or refreshing appearance does not write preferences`() = runTest(dispatcher) {
        preferences.stub {
            onBlocking { getThemeMode() } doReturn ThemeMode.DARK
            onBlocking { getUseDynamicColors() } doReturn true
        }
        val vm = viewModel()
        vm.refreshBackupAppearance()
        testScheduler.advanceUntilIdle()
        assertEquals(ThemeMode.DARK, vm.themeMode.value)
        assertEquals(true, vm.useDynamicColors.value)
        verify(preferences, never()).setTheme(any())
        verify(preferences, never()).setUseDynamicColors(any())

        vm.setThemeMode(ThemeMode.LIGHT)
        vm.setUseDynamicColors(false)
        testScheduler.advanceUntilIdle()
        verify(preferences).setTheme(ThemeMode.LIGHT)
        verify(preferences).setUseDynamicColors(false)
    }

    /** The setting keeps a copy of the name, and nobody updates it when the tag is renamed. */
    @Test
    fun `a renamed hidden tag shows its new name`() = runTest(dispatcher) {
        preferences.stub { on { hideTagFlow } doReturn flowOf(Tag(1, "kotlin")) }
        library.stub { on { getLocalTags() } doReturn flowOf(listOf(Tag(1, "kotlin-dev"), Tag(2, "android"))) }

        assertEquals("kotlin-dev", viewModel().tagToHide.first { it != null }?.name)
    }

    @Test
    fun `the library ignores a deleted hidden tag`() = runTest(dispatcher) {
        preferences.stub { on { hideTagFlow } doReturn flowOf(Tag(1, "kotlin")) }
        library.stub { on { getLocalTags() } doReturn flowOf(emptyList()) }

        val hiddenTag = viewModel().tagToHide
        backgroundScope.launch { hiddenTag.collect {} }
        testScheduler.runCurrent()
        assertEquals(null, hiddenTag.value?.name)
    }

    @Test
    fun `standalone observes live tags without starting a tag request`() = runTest(dispatcher) {
        val tags = MutableStateFlow(storedTags)
        library.stub { on { getLocalTags() } doReturn tags }
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.tagsState.collect {} }
        testScheduler.runCurrent()
        assertEquals(storedTags, viewModel.tagsState.value.data)
        val renamed = listOf(Tag(1, "kotlin-dev"))
        tags.value = renamed
        testScheduler.runCurrent()
        assertEquals(renamed, viewModel.tagsState.value.data)
    }

    @Test
    fun `standalone reads and writes reader settings and clears offline copies through the model`() = runTest(dispatcher) {
        val autoDownload = MutableSharedFlow<Boolean>(replay = 1)
        val size = MutableSharedFlow<ReaderFontSize>(replay = 1)
        preferences.stub {
            on { autoDownloadArticlesFlow } doReturn autoDownload
            on { readerFontSizeFlow } doReturn size
        }
        val articles = mock<OfflineArticles>().stub { on { storedBytes } doReturn flowOf(512L) }
        val viewModel = viewModel(articles = articles)
        val downloadSetting = requireNotNull(viewModel.autoDownloadArticles)
        val fontSetting = requireNotNull(viewModel.readerFontSize)
        backgroundScope.launch { downloadSetting.collect {} }
        backgroundScope.launch { fontSetting.collect {} }
        testScheduler.runCurrent()
        assertEquals(null, downloadSetting.value)
        assertEquals(null, fontSetting.value)
        autoDownload.emit(false)
        size.emit(ReaderFontSize.SMALLER)
        testScheduler.runCurrent()
        assertEquals(false, downloadSetting.value)
        assertEquals(ReaderFontSize.SMALLER, fontSetting.value)

        viewModel.setAutoDownloadArticles(true)
        viewModel.setReaderFontSize(ReaderFontSize.MEDIUM_SMALL)
        viewModel.clearOfflineArticles()
        testScheduler.runCurrent()
        verify(preferences).setAutoDownloadArticles(true)
        verify(preferences).setReaderFontSize(ReaderFontSize.MEDIUM_SMALL)
        verify(articles).removeAll()
        assertEquals(R.string.offline_clear_done, viewModel.storageMessage.value)
    }

}
