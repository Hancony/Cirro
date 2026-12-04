package com.nevoit.cirro.explore

import com.nevoit.cirro.backend.CirroBackend

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nevoit.cirro.data.model.ContentPage
import com.nevoit.cirro.data.model.ContentBlock
import com.nevoit.cirro.data.model.ContentState
import com.nevoit.cirro.data.model.withBlockOverrides
import com.nevoit.cirro.data.model.appendPage
import com.nevoit.cirro.data.model.QueueSource
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.dataOrNull
import com.nevoit.cirro.playback.PlaybackConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ExploreViewModel(private val backend: CirroBackend) : ViewModel() {
    data class State(
        val owner: Long? = null,
        val feed: Section<ContentPage> = Section.Loading,
        val loadingMore: Boolean = false,
        val loadMoreFailed: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private var moreJob: Job? = null
    private var appended: ContentPage? = null
    private var playbackJob: Job? = null
    private val blockJobs = mutableMapOf<String, Job>()
    private val overrides = mutableMapOf<String, ContentBlock>()

    fun load(owner: Long, widthDp: Float, heightDp: Float, retry: Boolean = false) {
        val current = _state.value
        if (current.owner == owner && (!retry || job?.isActive == true)) return
        job?.cancel()
        moreJob?.cancel()
        appended = null
        playbackJob?.cancel()
        blockJobs.values.forEach { it.cancel() }
        blockJobs.clear()
        overrides.clear()
        _state.value = State(owner)
        job = viewModelScope.launch {
            backend.music.discoveryContent(widthDp, heightDp).flowOn(Dispatchers.IO)
                .catch { error -> _state.update { it.copy(feed = Section.Failed(error.message ?: "加载失败")) } }
                .collect { page -> _state.update {
                    // 初始页面流可以继续更新；慢请求的快照不能覆盖已经加载的续页。
                    val combined = appended?.let(page::appendPage) ?: page
                    it.copy(feed = Section.Ready(combined.withBlockOverrides(overrides)))
                } }
        }
    }

    fun loadMore(owner: Long) {
        val current = _state.value
        if (current.owner != owner || current.loadingMore) return
        val page = current.feed.dataOrNull ?: return
        val continuation = page.continuation ?: return
        _state.value = current.copy(loadingMore = true, loadMoreFailed = false)
        moreJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { backend.music.discoveryContentMore(continuation) }
                .mapCatching { next ->
                    check(next.continuation == null || next.continuation != continuation) { "分页游标没有推进" }
                    next
                }
            result.getOrNull()?.let { next -> appended = appended?.appendPage(next) ?: next }
            _state.update { latest ->
                latest.copy(
                    feed = result.fold(
                        onSuccess = { next ->
                            val currentPage = latest.feed.dataOrNull ?: page
                            Section.Ready(currentPage.appendPage(next).withBlockOverrides(overrides))
                        },
                        onFailure = { latest.feed },
                    ),
                    loadingMore = false,
                    loadMoreFailed = result.isFailure,
                )
            }
        }
    }

    fun retryBlock(block: ContentBlock, owner: Long, widthDp: Float, heightDp: Float) {
        val key = block.requestKey ?: return load(owner, widthDp, heightDp, retry = true)
        if (blockJobs[key]?.isActive == true) return
        fun publish(updated: ContentBlock) {
            overrides[key] = updated.copy(requestKey = key)
            _state.update { current -> current.copy(feed = current.feed.dataOrNull?.let { page ->
                Section.Ready(page.withBlockOverrides(overrides))
            } ?: current.feed) }
        }
        publish(block.copy(state = ContentState.Loading))
        blockJobs[key] = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { backend.music.contentBlock(key).mapCatching {
                require(it.key == block.key) { "模块重试返回了其他模块" }
                it
            } }
            publish(result.getOrElse { block.copy(state = ContentState.Failed, error = it.message.orEmpty()) })
        }
    }

    fun playSongs(playback: PlaybackConnection, songs: List<Song>, index: Int, source: QueueSource, resolve: Boolean) {
        playbackJob?.cancel()
        if (!resolve) return playback.playSongs(songs, index, source)
        playbackJob = viewModelScope.launch {
            val details = withContext(Dispatchers.IO) {
                backend.music.songDetail(songs.map { it.id }).getOrNull().orEmpty().associateBy { it.id }
            }
            playback.playSongs(songs.map { details[it.id] ?: it }, index, source)
        }
    }
}
