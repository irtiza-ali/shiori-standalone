package com.desarrollodroide.pagekeeper.ui.tags

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.common.result.Result
import com.desarrollodroide.model.Tag
import com.desarrollodroide.data.repository.DuplicateTagNameException
import com.desarrollodroide.pagekeeper.R
import com.desarrollodroide.data.repository.LocalBookmarkLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TagsViewModel(
    private val localLibrary: LocalBookmarkLibrary,
) : ViewModel() {
    val tags = localLibrary.getLocalTags()
        .stateIn<List<Tag>?>(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** One-shot message for failures that should not blank the list, e.g. a rejected rename. */
    private val _actionError = MutableStateFlow<Int?>(null)
    val actionError = _actionError.asStateFlow()

    fun createTag(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            localLibrary.createTag(
                name = name,
            ).collect { it.reportIfFailed(R.string.tag_create_failed) }
        }
    }

    fun renameTag(tag: Tag, newName: String) {
        if (newName.isBlank() || newName.trim() == tag.name) return
        viewModelScope.launch {
            localLibrary.renameTag(
                tagId = tag.id,
                name = newName,
            ).collect { it.reportIfFailed(R.string.tag_rename_failed) }
        }
    }

    fun deleteTag(tag: Tag) {
        viewModelScope.launch {
            localLibrary.deleteTag(
                tagId = tag.id,
            ).collect { it.reportIfFailed(R.string.tag_delete_failed) }
        }
    }

    fun clearActionError() {
        _actionError.value = null
    }

    private fun <T> Result<T>.reportIfFailed(fallback: Int) {
        if (this is Result.Error) {
            Log.w(TAG, "Tag operation failed", error?.throwable)
            _actionError.value = if (error?.throwable is DuplicateTagNameException) R.string.tag_name_duplicate else fallback
        }
    }

    private companion object {
        const val TAG = "TagsViewModel"
    }
}
