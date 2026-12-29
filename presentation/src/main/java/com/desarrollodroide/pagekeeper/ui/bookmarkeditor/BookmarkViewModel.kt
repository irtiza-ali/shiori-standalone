package com.desarrollodroide.pagekeeper.ui.bookmarkeditor

import androidx.annotation.StringRes
import com.desarrollodroide.pagekeeper.R

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.EditedField
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import com.desarrollodroide.data.repository.DuplicateBookmarkException
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

class BookmarkViewModel(
    private val localLibrary: LocalBookmarkLibrary,
    private val settingsPreferenceDataSource: SettingsPreferenceDataSource,
) : ViewModel() {

    var autoAddBookmark: Boolean = false
        private set

    private val defaultsLoaded: Job = viewModelScope.launch {
        autoAddBookmark = settingsPreferenceDataSource.autoAddBookmarkFlow.first()
    }

    suspend fun awaitDefaults() = defaultsLoaded.join()

    val availableTags: StateFlow<List<Tag>> = localLibrary.getLocalTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var autoAddJob: Deferred<Boolean>? = null

    /**
     * Saves the shared link with the defaults. The job ends once it is stored and queued.
     *
     * Only once per share: a rotation while it saves recreates the activity, which asks again with
     * the same link, and this view model is still the same one.
     */
    fun autoAddBookmark(
        url: String,
        title: String,
    ): Deferred<Boolean> {
        if (!isPlausibleBookmarkUrl(url)) {
            saveErrorMessage = R.string.bookmark_link_invalid
            return CompletableDeferred(false)
        }
        return autoAddJob ?: saveBookmark(
            url = normalizeBookmarkUrl(url),
            title = title,
            tags = emptyList(),
        ).also { autoAddJob = it }
    }

    fun saveBookmark(url: String, title: String, tags: List<Tag>) = save {
        localLibrary.add(Bookmark(url = url, title = title, tags = tags))
    }

    fun editBookmark(bookmark: Bookmark, editedFields: Set<EditedField>) = save {
        localLibrary.edit(bookmark, editedFields)
    }

    @get:StringRes
    var saveErrorMessage: Int = R.string.bookmark_save_failed
        private set

    val lastSaveWasDuplicate get() = saveErrorMessage == R.string.bookmark_already_saved

    private fun save(write: suspend () -> Unit): Deferred<Boolean> = viewModelScope.async {
        try {
            write()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            saveErrorMessage = if (e is DuplicateBookmarkException) R.string.bookmark_already_saved
            else R.string.bookmark_save_failed
            Log.e("BookmarkViewModel", "Could not save bookmark", e)
            false
        }
    }

}
