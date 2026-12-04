package com.nevoit.cirro.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nevoit.cirro.backend.CirroBackend
import com.nevoit.cirro.data.model.DisplayPage
import com.nevoit.cirro.data.model.appendPage
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.dataOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class DisplayPageViewModel(
    private val backend: CirroBackend,
    private val pageKey: String,
) : ViewModel() {
    data class State(
        val owner: Long? = null,
        val page: Section<DisplayPage> = Section.Loading,
        val loadingMore: Set<String> = emptySet(),
        val loadMoreFailed: Set<String> = emptySet(),
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private var loadJob: Job? = null
    private val moreJobs = mutableMapOf<String, Job>()

    fun load(owner: Long, retry: Boolean = false) {
        if (_state.value.owner == owner && (!retry || loadJob?.isActive == true)) return
        loadJob?.cancel()
        moreJobs.values.forEach { it.cancel() }
        moreJobs.clear()
        _state.value = State(owner)
        loadJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { backend.music.displayPage(pageKey).getOrThrow() }
                    .onFailure { if (it is CancellationException) throw it }
            }
            _state.value = State(owner, result.fold(
                onSuccess = { Section.Ready(it) },
                onFailure = { Section.Failed(it.message ?: "加载失败") },
            ))
        }
    }

    fun loadMore(listKey: String, retry: Boolean = false) {
        val state = _state.value
        if (loadJob?.isActive == true || listKey in state.loadingMore || (!retry && listKey in state.loadMoreFailed)) return
        val list = state.page.dataOrNull?.lists?.firstOrNull { it.key == listKey } ?: return
        val cursor = list.nextCursor ?: return
        _state.value = state.copy(loadingMore = state.loadingMore + listKey, loadMoreFailed = state.loadMoreFailed - listKey)
        moreJobs[listKey] = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { list.appendPage(backend.music.displayPageItems(pageKey, listKey, cursor).getOrThrow(), cursor) }
                    .onFailure { if (it is CancellationException) throw it }
            }
            _state.update { current ->
                current.copy(
                    page = result.getOrNull()?.let { updated ->
                        current.page.dataOrNull?.let { page ->
                            Section.Ready(page.copy(lists = page.lists.map { if (it.key == listKey) updated else it }))
                        }
                    } ?: current.page,
                    loadingMore = current.loadingMore - listKey,
                    loadMoreFailed = if (result.isFailure) current.loadMoreFailed + listKey else current.loadMoreFailed - listKey,
                )
            }
        }
    }
}
