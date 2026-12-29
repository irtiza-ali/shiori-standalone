package com.desarrollodroide.pagekeeper.ui.readablecontent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.desarrollodroide.data.website.OfflineArticles
import com.desarrollodroide.data.website.OfflineArticleState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ReadableContentViewModel(private val offlineArticles: OfflineArticles) : ViewModel() {
    private var loading: Job? = null
    private val _offlineArticle = MutableStateFlow<OfflineArticleState?>(null)
    val offlineArticle = _offlineArticle.asStateFlow()

    fun downloadArticle(id: Int) {
        viewModelScope.launch { offlineArticles.download(id) }
    }

    fun load(bookmarkId: Int) {
        loading?.cancel()
        _offlineArticle.value = null
        loading = viewModelScope.launch {
            offlineArticles.observe(bookmarkId).collect { _offlineArticle.value = it }
        }
    }
}
