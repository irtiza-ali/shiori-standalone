package com.desarrollodroide.data.local.preferences

import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.flow.Flow

interface SettingsPreferenceDataSource {

    val compactViewFlow: Flow<Boolean>
    val useTwoPaneLayoutFlow: Flow<Boolean>
    val readerFontSizeFlow: Flow<ReaderFontSize>
    suspend fun setReaderFontSize(size: ReaderFontSize)
    val lastHighlightColor: Flow<HighlightColor>
    suspend fun setLastHighlightColor(color: HighlightColor)
    val readerStyleFlow: Flow<ReaderStyle>
    suspend fun updateReaderStyle(change: (ReaderStyle) -> ReaderStyle)

    val autoDownloadArticlesFlow: Flow<Boolean>
    suspend fun setAutoDownloadArticles(enabled: Boolean)
    val autoAddBookmarkFlow: Flow<Boolean>
    val hideTagFlow: Flow<Tag?>
    val selectedCategoriesFlow: Flow<List<String>>

    suspend fun restoreLibrarySettings(settings: LibrarySettings?, hiddenTag: Tag?)
    suspend fun setTheme(mode: ThemeMode)
    suspend fun getAppearance(): Pair<ThemeMode, Boolean>
    suspend fun getThemeMode(): ThemeMode
    suspend fun setCompactView(isCompactView: Boolean)
    suspend fun setUseTwoPaneLayout(useTwoPane: Boolean)
    suspend fun setAutoAddBookmark(isAutoAddBookmark: Boolean)
    suspend fun setSelectedCategories(categories: List<String>)
    suspend fun getUseDynamicColors(): Boolean
    suspend fun setUseDynamicColors(newValue: Boolean)
    suspend fun setHideTag(tag: Tag?)
    suspend fun addSelectedCategory(tag: Tag)
    suspend fun removeSelectedCategory(tag: Tag)
    suspend fun removeDeletedTag(tagId: Int)
    suspend fun getLastCrashLog(): String
    suspend fun setLastCrashLog(crash: String)
    suspend fun clearLastCrashLog()
}

data class LibrarySettings(
    val theme: ThemeMode? = null,
    val dynamicColors: Boolean? = null,
    val compactView: Boolean? = null,
    val twoPane: Boolean? = null,
    val autoAdd: Boolean? = null,
    val autoDownloadArticles: Boolean? = null,
    val readerFontSize: ReaderFontSize? = null,
    val readerStyle: ReaderStyle? = null,
    val highlightColor: HighlightColor? = null,
)
