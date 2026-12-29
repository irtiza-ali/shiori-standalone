package com.desarrollodroide.pagekeeper.ui.settings


import android.util.Log
import androidx.compose.runtime.State
import com.desarrollodroide.data.local.preferences.ReaderFontSize
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.pagekeeper.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import com.desarrollodroide.pagekeeper.helpers.ThemeManager
import com.desarrollodroide.pagekeeper.ui.components.UiState
import com.desarrollodroide.pagekeeper.ui.components.error
import com.desarrollodroide.pagekeeper.ui.components.isLoading
import com.desarrollodroide.pagekeeper.ui.components.success
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.model.Tag
import com.desarrollodroide.pagekeeper.extensions.bytesToDisplaySize
import com.desarrollodroide.pagekeeper.extensions.clearCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsPreferenceDataSource: SettingsPreferenceDataSource,
    private val themeManager: ThemeManager,
    private val imageLoader: ImageLoader,
    private val offlineArticles: OfflineArticles,
    localLibrary: LocalBookmarkLibrary,
) : ViewModel() {
    private val localTags = localLibrary.getLocalTags()
        .distinctUntilChanged()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    val tagsState: StateFlow<UiState<List<Tag>>> = localTags.map { UiState(data = it, idle = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState(idle = true))

    private val _cacheSize = MutableStateFlow("Calculating...")
    val cacheSize: StateFlow<String> = _cacheSize.asStateFlow()

    val useDynamicColors: State<Boolean> get() = themeManager.useDynamicColors
    val themeMode: State<ThemeMode> get() = themeManager.themeMode

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settingsPreferenceDataSource.setTheme(mode)
            themeManager.themeMode.value = mode
        }
    }

    fun setUseDynamicColors(enabled: Boolean) {
        viewModelScope.launch {
            settingsPreferenceDataSource.setUseDynamicColors(enabled)
            themeManager.useDynamicColors.value = enabled
        }
    }

    fun refreshBackupAppearance() {
        viewModelScope.launch {
            themeManager.themeMode.value = settingsPreferenceDataSource.getThemeMode()
            themeManager.useDynamicColors.value = settingsPreferenceDataSource.getUseDynamicColors()
        }
    }

    val compactView = settingsPreferenceDataSource.compactViewFlow
        .stateIn<Boolean?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val autoDownloadArticles = settingsPreferenceDataSource.autoDownloadArticlesFlow
        .stateIn<Boolean?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val readerFontSize = settingsPreferenceDataSource.readerFontSizeFlow
        .stateIn<ReaderFontSize?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val offlineArticleBytes = offlineArticles.storedBytes
        .stateIn<Long?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val thumbnailBytes = localLibrary.thumbnailBytes
        ?.stateIn<Long?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setAutoDownloadArticles(enabled: Boolean) {
        viewModelScope.launch { settingsPreferenceDataSource.setAutoDownloadArticles(enabled) }
    }

    fun setReaderFontSize(size: ReaderFontSize) {
        viewModelScope.launch { settingsPreferenceDataSource.setReaderFontSize(size) }
    }

    fun queueLibraryMaintenance(refresh: Boolean) {
        runStorageAction(R.string.library_download_queued, R.string.library_download_failed) {
            offlineArticles.queueLibraryMaintenance(refresh)
        }
    }

    fun clearOfflineArticles() {
        runStorageAction(R.string.offline_clear_done, R.string.offline_clear_failed) {
            offlineArticles.removeAll()
        }
    }

    val autoAddBookmark = settingsPreferenceDataSource.autoAddBookmarkFlow
        .stateIn<Boolean?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // The setting keeps the name the tag had when it was hidden, so a rename has to be looked up.
    val tagToHide: StateFlow<Tag?> = combine(
        settingsPreferenceDataSource.hideTagFlow,
        localTags,
    ) { hidden, tags ->
        tags.firstOrNull { it.id == hidden?.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setAutoAddBookmark(value: Boolean) {
        viewModelScope.launch {
            settingsPreferenceDataSource.setAutoAddBookmark(value)
        }
    }

    fun setCompactView(isCompact: Boolean) {
        viewModelScope.launch {
            settingsPreferenceDataSource.setCompactView(isCompact)
        }
    }

    fun setHideTag(tag: Tag?) {
        viewModelScope.launch {
            settingsPreferenceDataSource.setHideTag(tag)
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSize.value = withContext(Dispatchers.IO) {
                (imageLoader.diskCache?.size ?: 0L).bytesToDisplaySize()
            }
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    fun clearImageCache() {
        runStorageAction(R.string.image_cache_clear_done, R.string.image_cache_clear_failed) {
            imageLoader.clearCache()
            _cacheSize.value = withContext(Dispatchers.IO) {
                (imageLoader.diskCache?.size ?: 0L).bytesToDisplaySize()
            }
        }
    }

    private val _storageMessage = MutableStateFlow<Int?>(null)
    val storageMessage = _storageMessage.asStateFlow()
    private var storageActionRunning = false

    fun dismissStorageMessage() {
        _storageMessage.value = null
    }

    private fun runStorageAction(success: Int, failure: Int, action: suspend () -> Unit) {
        if (storageActionRunning) return
        storageActionRunning = true
        viewModelScope.launch {
            try {
                action()
                _storageMessage.value = success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Settings storage action failed", e)
                _storageMessage.value = failure
            } finally {
                storageActionRunning = false
            }
        }
    }

    private companion object {
        const val TAG = "SettingsViewModel"
    }
}
