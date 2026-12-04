package com.nevoit.cirro.detail

import com.nevoit.cirro.backend.CirroBackend

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nevoit.cirro.data.model.ContentBlock
import com.nevoit.cirro.data.model.ContentPage
import com.nevoit.cirro.data.model.ContentState
import com.nevoit.cirro.data.model.MusicGenre
import com.nevoit.cirro.data.model.withBlockOverrides
import com.nevoit.cirro.data.model.MusicGenreContent
import com.nevoit.cirro.data.model.MusicGenrePage
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.dataOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val Latest = 1

@Serializable
enum class MusicGenreShelf(val title: String, val content: MusicGenreContent, val sort: Int) {
    Songs("最新歌曲", MusicGenreContent.SONGS, Latest),
    Playlists("歌单", MusicGenreContent.PLAYLISTS, 0),
    Releases("最新发行", MusicGenreContent.ALBUMS, Latest),
    Essentials("代表作", MusicGenreContent.ALBUMS, 0),
}

internal class MusicGenreViewModel(
    private val backend: CirroBackend,
    private val genre: MusicGenre,
) : ViewModel() {
    private val _state = MutableStateFlow<Section<ContentPage>>(Section.Loading)
    val state = _state.asStateFlow()
    private var job: Job? = null
    private val retries = mutableMapOf<String, Job>()
    private val overrides = mutableMapOf<String, ContentBlock>()
    private var playbackJob: Job? = null

    init {
        load()
    }

    fun load() {
        job?.cancel()
        retries.values.forEach { it.cancel() }
        retries.clear()
        overrides.clear()
        _state.value = Section.Loading
        job = viewModelScope.launch {
            backend.music.genreContent(genre).flowOn(Dispatchers.IO)
                .catch { _state.value = Section.Failed(it.message ?: "加载失败") }
                .collect { page ->
                    _state.value = Section.Ready(page.withBlockOverrides(overrides))
                }
        }
    }

    fun retry(block: ContentBlock) {
        val requestKey = block.requestKey ?: return load()
        if (retries[requestKey]?.isActive == true) return
        fun publish(updated: ContentBlock) {
            overrides[requestKey] = updated.copy(requestKey = requestKey)
            _state.update { current -> current.dataOrNull?.let { page ->
                Section.Ready(page.withBlockOverrides(overrides))
            } ?: current }
        }
        publish(block.copy(state = ContentState.Loading))
        retries[requestKey] = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { backend.music.contentBlock(requestKey).mapCatching {
                require(it.key == block.key) { "模块重试返回了其他模块" }
                it
            } }
            publish(result.getOrElse { block.copy(state = ContentState.Failed, error = it.message.orEmpty()) })
        }
    }

    fun playSongs(
        playback: com.nevoit.cirro.playback.PlaybackConnection,
        songs: List<com.nevoit.cirro.data.model.Song>,
        index: Int,
        source: com.nevoit.cirro.data.model.QueueSource,
        resolve: Boolean,
    ) {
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

internal class MusicGenreShelfViewModel(
    private val backend: CirroBackend,
    private val id: Long,
    private val shelf: MusicGenreShelf,
) : ViewModel() {
    data class State(
        val page: Section<MusicGenrePage> = Section.Loading,
        val loadingMore: Boolean = false,
        val loadMoreFailed: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private var loading = false

    init {
        load()
    }

    fun load() = loadPage(cursor = 0, previous = null)

    fun loadMore() {
        val current = _state.value.page.dataOrNull ?: return
        val cursor = current.nextCursor ?: return
        loadPage(cursor, current)
    }

    private fun loadPage(cursor: Long, previous: MusicGenrePage?) {
        if (loading) return
        loading = true
        _state.value = if (cursor == 0L) State() else _state.value.copy(
            loadingMore = true,
            loadMoreFailed = false,
        )
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    backend.music.musicGenrePage(id, shelf.content, cursor = cursor, sort = shelf.sort).map { page ->
                        if (previous == null) page else page.copy(
                            songs = (previous.songs + page.songs).distinctBy { it.id },
                            collections = (previous.collections + page.collections).distinctBy { it.id },
                        )
                    }
                }
                _state.value = result.fold(
                    onSuccess = { State(page = Section.Ready(it)) },
                    onFailure = { error ->
                        if (cursor == 0L) State(page = Section.Failed(error.message.orEmpty()))
                        else _state.value.copy(loadingMore = false, loadMoreFailed = true)
                    },
                )
            } finally {
                loading = false
            }
        }
    }
}

private fun <T> Result<T>.toSection(): Section<T> = fold(
    onSuccess = { Section.Ready(it) },
    onFailure = { Section.Failed(it.message.orEmpty()) },
)
