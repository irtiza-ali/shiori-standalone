package com.desarrollodroide.pagekeeper.ui.tags

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.common.result.Result
import com.desarrollodroide.model.Tag
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TagsViewModel(
    private val localLibrary: LocalBookmarkLibrary,
) : ViewModel() {
    val tags = localLibrary.getLocalTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** One-shot message for failures that should not blank the list, e.g. a rejected rename. */
    private val _actionError = MutableStateFlow<String?>(null)
    val actionError = _actionError.asStateFlow()

    fun createTag(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            localLibrary.createTag(
                name = name,
            ).collect { it.reportIfFailed("Could not create tag") }
        }
    }

    fun renameTag(tag: Tag, newName: String) {
        if (newName.isBlank() || newName.trim() == tag.name) return
        viewModelScope.launch {
            localLibrary.renameTag(
                tagId = tag.id,
                name = newName,
            ).collect { it.reportIfFailed("Could not rename tag") }
        }
    }

    fun deleteTag(tag: Tag) {
        viewModelScope.launch {
            localLibrary.deleteTag(
                tagId = tag.id,
            ).collect { it.reportIfFailed("Could not delete tag") }
        }
    }

    fun clearActionError() {
        _actionError.value = null
    }

    private fun <T> Result<T>.reportIfFailed(what: String) {
        if (this is Result.Error) {
            Log.v(TAG, "$what: ${error?.message}")
            _actionError.value = error?.message ?: what
        }
    }

    private companion object {
        const val TAG = "TagsViewModel"
    }
}
