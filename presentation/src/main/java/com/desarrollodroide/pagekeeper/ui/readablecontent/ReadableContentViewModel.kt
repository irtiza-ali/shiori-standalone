package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.OfflineArticleState
import com.desarrollodroide.model.Bookmark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@OptIn(FlowPreview::class)
class ReadableContentViewModel(
    private val offlineArticles: OfflineArticles,
    private val library: LocalBookmarkLibrary,
) : ViewModel() {
    private var loading: Job? = null
    private var loadedId: Int? = null
    private val _offlineArticle = MutableStateFlow<OfflineArticleState?>(null)
    val offlineArticle = _offlineArticle.asStateFlow()
    private val _bookmark = MutableStateFlow<Bookmark?>(null)
    val bookmark = _bookmark.asStateFlow()
    private val _bookmarkLoaded = MutableStateFlow(false)
    val bookmarkLoaded = _bookmarkLoaded.asStateFlow()
    val libraryTags = library.getLocalTags()
    private val _tagError = MutableStateFlow(false)
    val tagError = _tagError.asStateFlow()
    private val _downloadError = MutableStateFlow(false)
    val downloadError = _downloadError.asStateFlow()

    private val pendingPosition = MutableStateFlow<ReadingPosition?>(null)
    private val positionWrites = Mutex()
    private var lastSavedPosition: ReadingPosition? = null

    init {
        viewModelScope.launch {
            pendingPosition.debounce(500).collect { position ->
                if (position != null) savePosition(position)
            }
        }
    }

    fun downloadArticle(id: Int) {
        viewModelScope.launch {
            try {
                offlineArticles.download(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ReadableContent", "Could not queue article download", e)
                _downloadError.value = true
            }
        }
    }

    fun clearDownloadError() {
        _downloadError.value = false
    }

    fun load(bookmarkId: Int) {
        if (loadedId == bookmarkId) return
        loadedId = bookmarkId
        loading?.cancel()
        _offlineArticle.value = null
        _bookmarkLoaded.value = false
        _bookmark.value = null
        loading = viewModelScope.launch {
            launch { offlineArticles.observe(bookmarkId).collect { _offlineArticle.value = it } }
            launch {
                library.observeBookmark(bookmarkId).collect {
                    _bookmark.value = it
                    _bookmarkLoaded.value = true
                }
            }
        }
    }

    fun updateReadingPosition(id: Int, url: String, progress: Float) {
        pendingPosition.value = ReadingPosition(id, url, progress)
    }

    fun flushReadingPosition(id: Int, url: String) {
        val position = pendingPosition.value?.takeIf { it.id == id && it.url == url } ?: return
        // This one Room write may finish after the navigation entry is destroyed.
        viewModelScope.launch(NonCancellable, start = CoroutineStart.UNDISPATCHED) {
            savePosition(position)
        }
    }

    override fun onCleared() {
        pendingPosition.value?.let { flushReadingPosition(it.id, it.url) }
        super.onCleared()
    }

    private suspend fun savePosition(position: ReadingPosition) {
        positionWrites.withLock {
            if (lastSavedPosition === position || pendingPosition.value !== position) return
            try {
                offlineArticles.updateReadingPosition(position.id, position.url, position.progress)
                lastSavedPosition = position
                pendingPosition.compareAndSet(position, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ReadableContent", "Could not save reading position", e)
            }
        }
    }

    fun addTag(id: Int, name: String) = changeTags { library.addBookmarkTag(id, name) }

    fun removeTag(id: Int, tagId: Int) = changeTags { library.removeBookmarkTag(id, tagId) }

    private fun changeTags(change: suspend () -> Unit) {
        viewModelScope.launch {
            _tagError.value = false
            try {
                change()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _tagError.value = true
            }
        }
    }

    private data class ReadingPosition(val id: Int, val url: String, val progress: Float)
}
