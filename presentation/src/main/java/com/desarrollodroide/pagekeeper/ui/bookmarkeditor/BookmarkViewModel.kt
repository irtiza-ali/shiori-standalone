package com.desarrollodroide.pagekeeper.ui.bookmarkeditor

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.data.local.preferences.SettingsPreferenceDataSource
import com.desarrollodroide.data.local.room.dao.BookmarksDao
import com.desarrollodroide.domain.usecase.AddBookmarkUseCase
import com.desarrollodroide.domain.usecase.EditBookmarkUseCase
import com.desarrollodroide.model.Bookmark
import com.desarrollodroide.model.EditedField
import com.desarrollodroide.model.Tag
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.desarrollodroide.data.repository.DuplicateBookmarkException
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class BookmarkViewModel(
    bookmarkDatabase: BookmarksDao,
    private val bookmarkAdditionUseCase: AddBookmarkUseCase,
    private val editBookmarkUseCase: EditBookmarkUseCase,
    private val settingsPreferenceDataSource: SettingsPreferenceDataSource,
    localLibrary: LocalBookmarkLibrary? = null,
) : ViewModel() {

    var autoAddBookmark: Boolean = false
        private set

    var makeArchivePublic: Boolean = false
    var createEbook: Boolean = false
    var createArchive: Boolean = false

    private val defaultsLoaded: Job = viewModelScope.launch { initializePreferences() }

    /**
     * Waits for the defaults chosen in Settings. [autoAddBookmark], [createArchive], [createEbook]
     * and [makeArchivePublic] are false until then, whatever Settings says, so the activity has to
     * call this before it decides anything from them or draws the editor.
     */
    suspend fun awaitDefaults() = defaultsLoaded.join()

    private suspend fun initializePreferences() {
        makeArchivePublic = settingsPreferenceDataSource.makeArchivePublicFlow.first()
        createEbook = settingsPreferenceDataSource.createEbookFlow.first()
        createArchive = settingsPreferenceDataSource.createArchiveFlow.first()
        autoAddBookmark = settingsPreferenceDataSource.autoAddBookmarkFlow.first()
    }

    val availableTags: StateFlow<List<Tag>> = (localLibrary?.getLocalTags() ?: bookmarkDatabase.getAll()
        .map { bookmarks ->
            bookmarks.flatMap { it.tags }.distinct()
        })
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = listOf()
        )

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
    ): Deferred<Boolean> = autoAddJob ?: saveBookmark(
        url = url,
        title = title,
        tags = emptyList(),
        createArchive = createArchive,
        makeArchivePublic = makeArchivePublic,
        createEbook = createEbook
    ).also { autoAddJob = it }

    fun saveBookmark(
        url: String,
        title: String,
        tags: List<Tag>,
        createArchive: Boolean,
        makeArchivePublic: Boolean,
        createEbook: Boolean
    ) = save {
        bookmarkAdditionUseCase.invoke(
            bookmark = Bookmark(
                url = url,
                title = title,
                tags = tags,
                createArchive = createArchive,
                createEbook = createEbook,
                public = if (makeArchivePublic) 1 else 0
            )
        )
    }

    fun editBookmark(bookmark: Bookmark, editedFields: Set<EditedField>) = save {
        editBookmarkUseCase.invoke(
            bookmark = bookmark,
            editedFields = editedFields,
        )
    }

    var saveErrorMessage: String = "Could not save bookmark"
        private set

    private fun save(write: suspend () -> Unit): Deferred<Boolean> = viewModelScope.async {
        try {
            write()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            saveErrorMessage = if (e is DuplicateBookmarkException) e.message.orEmpty() else "Could not save bookmark"
            Log.e("BookmarkViewModel", saveErrorMessage, e)
            false
        }
    }

    /** Shiori takes a new bookmark from an administrator only, and drops the connection on anybody else. */
    suspend fun canAddBookmarks(): Boolean = !settingsPreferenceDataSource.getUser().first().account.isKnownNotAdmin

    fun userHasSession() = runBlocking {
        settingsPreferenceDataSource.getUser().first().hasSession()
    }
}
