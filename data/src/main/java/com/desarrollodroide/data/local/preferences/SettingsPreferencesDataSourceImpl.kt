package com.desarrollodroide.data.local.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.desarrollodroide.data.helpers.ThemeMode
import com.desarrollodroide.model.HighlightColor
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal object PreferenceKeys {
    val theme = stringPreferencesKey("theme_mode")
    val dynamicColors = booleanPreferencesKey("use_dynamic_colors")
    val highlightColor = stringPreferencesKey("last_highlight_color")
    val readerStyle = stringPreferencesKey("reader_style")
    val font = stringPreferencesKey("reader_font_size")
    val autoDownload = booleanPreferencesKey("auto_download_articles")
    val compactView = booleanPreferencesKey("compact_view")
    val useTwoPaneLayout = booleanPreferencesKey("use_two_pane_layout")
    val autoAddBookmark = booleanPreferencesKey("auto_add_bookmark")
    val selectedCategories = stringSetPreferencesKey("selected_categories")
    val lastCrashLog = stringPreferencesKey("last_crash_log")
    val hiddenTagId = intPreferencesKey("hidden_tag_id")
    val hiddenTagName = stringPreferencesKey("hidden_tag_name")
}

class SettingsPreferencesDataSourceImpl(
    private val dataStore: DataStore<Preferences>,
) : SettingsPreferenceDataSource {
    override val compactViewFlow = preference(PreferenceKeys.compactView, false)
    override val useTwoPaneLayoutFlow = preference(PreferenceKeys.useTwoPaneLayout, false)
    override val autoAddBookmarkFlow = preference(PreferenceKeys.autoAddBookmark, false)
    override val autoDownloadArticlesFlow = preference(PreferenceKeys.autoDownload, true)
    override val readerFontSizeFlow = dataStore.data.map {
        ReaderFontSize.fromStoredName(it[PreferenceKeys.font]) ?: ReaderFontSize.STANDARD
    }
    override val lastHighlightColor = dataStore.data.map { preferences ->
        HighlightColor.entries.firstOrNull { it.name == preferences[PreferenceKeys.highlightColor] }
            ?: HighlightColor.YELLOW
    }

    override suspend fun setLastHighlightColor(color: HighlightColor) = set(PreferenceKeys.highlightColor, color.name)

    override val readerStyleFlow = dataStore.data.map { ReaderStyle.decode(it[PreferenceKeys.readerStyle]) }

    override suspend fun updateReaderStyle(change: (ReaderStyle) -> ReaderStyle) {
        dataStore.edit { preferences ->
            val current = ReaderStyle.decode(preferences[PreferenceKeys.readerStyle])
            preferences[PreferenceKeys.readerStyle] = change(current).encode()
        }
    }

    override val selectedCategoriesFlow = dataStore.data.map {
        it[PreferenceKeys.selectedCategories].orEmpty().toList()
    }
    override val hideTagFlow = dataStore.data.map { preferences ->
        val id = preferences[PreferenceKeys.hiddenTagId]
        val name = preferences[PreferenceKeys.hiddenTagName]
        if (id == null || name == null) null else Tag(id = id, name = name)
    }

    override suspend fun getAppearance(): Pair<ThemeMode, Boolean> {
        val preferences = dataStore.data.first()
        return themeMode(preferences) to (preferences[PreferenceKeys.dynamicColors] ?: false)
    }

    override suspend fun getThemeMode() = themeMode(dataStore.data.first())
    override suspend fun getUseDynamicColors() = dataStore.data.first()[PreferenceKeys.dynamicColors] ?: false
    override suspend fun getLastCrashLog() = dataStore.data.first()[PreferenceKeys.lastCrashLog].orEmpty()

    override suspend fun setTheme(mode: ThemeMode) = set(PreferenceKeys.theme, mode.name)
    override suspend fun setUseDynamicColors(newValue: Boolean) = set(PreferenceKeys.dynamicColors, newValue)
    override suspend fun setReaderFontSize(size: ReaderFontSize) = set(PreferenceKeys.font, size.name)
    override suspend fun setAutoDownloadArticles(enabled: Boolean) = set(PreferenceKeys.autoDownload, enabled)
    override suspend fun setCompactView(isCompactView: Boolean) = set(PreferenceKeys.compactView, isCompactView)
    override suspend fun setUseTwoPaneLayout(useTwoPane: Boolean) = set(PreferenceKeys.useTwoPaneLayout, useTwoPane)
    override suspend fun setAutoAddBookmark(isAutoAddBookmark: Boolean) = set(PreferenceKeys.autoAddBookmark, isAutoAddBookmark)
    override suspend fun setLastCrashLog(crash: String) = set(PreferenceKeys.lastCrashLog, crash)
    override suspend fun clearLastCrashLog() {
        dataStore.edit { it.remove(PreferenceKeys.lastCrashLog) }
    }

    override suspend fun setSelectedCategories(categories: List<String>) = set(PreferenceKeys.selectedCategories, categories.toSet())

    override suspend fun addSelectedCategory(tag: Tag) {
        dataStore.edit { it[PreferenceKeys.selectedCategories] = it[PreferenceKeys.selectedCategories].orEmpty() + tag.id.toString() }
    }

    override suspend fun removeSelectedCategory(tag: Tag) {
        dataStore.edit { it[PreferenceKeys.selectedCategories] = it[PreferenceKeys.selectedCategories].orEmpty() - tag.id.toString() }
    }

    override suspend fun setHideTag(tag: Tag?) {
        dataStore.edit { it.writeHiddenTag(tag) }
    }

    override suspend fun restoreLibrarySettings(settings: LibrarySettings?, hiddenTag: Tag?) {
        dataStore.edit { values ->
            values.remove(PreferenceKeys.selectedCategories)
            values.writeHiddenTag(hiddenTag)
            settings?.let {
                it.theme?.let { theme -> values[PreferenceKeys.theme] = theme.name }
                it.dynamicColors?.let { enabled -> values[PreferenceKeys.dynamicColors] = enabled }
                it.compactView?.let { enabled -> values[PreferenceKeys.compactView] = enabled }
                it.twoPane?.let { enabled -> values[PreferenceKeys.useTwoPaneLayout] = enabled }
                it.autoAdd?.let { enabled -> values[PreferenceKeys.autoAddBookmark] = enabled }
                it.autoDownloadArticles?.let { enabled -> values[PreferenceKeys.autoDownload] = enabled }
                it.readerFontSize?.let { size -> values[PreferenceKeys.font] = size.name }
                it.readerStyle?.let { style -> values[PreferenceKeys.readerStyle] = style.encode() }
                it.highlightColor?.let { color -> values[PreferenceKeys.highlightColor] = color.name }
            }
        }
    }

    private fun MutablePreferences.writeHiddenTag(tag: Tag?) {
        if (tag == null) {
            remove(PreferenceKeys.hiddenTagId)
            remove(PreferenceKeys.hiddenTagName)
        } else {
            this[PreferenceKeys.hiddenTagId] = tag.id
            this[PreferenceKeys.hiddenTagName] = tag.name
        }
    }

    override suspend fun removeDeletedTag(tagId: Int) {
        dataStore.edit {
            if (it[PreferenceKeys.hiddenTagId] == tagId) {
                it.remove(PreferenceKeys.hiddenTagId)
                it.remove(PreferenceKeys.hiddenTagName)
            }
            it[PreferenceKeys.selectedCategories] = it[PreferenceKeys.selectedCategories].orEmpty() - tagId.toString()
        }
    }

    private fun themeMode(preferences: Preferences): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == preferences[PreferenceKeys.theme] } ?: ThemeMode.AUTO

    private fun <T> preference(key: Preferences.Key<T>, default: T) = dataStore.data.map { it[key] ?: default }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }
}
