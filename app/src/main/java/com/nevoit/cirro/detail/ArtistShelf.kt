package com.nevoit.cirro.detail

import androidx.compose.animation.core.tween
import com.nevoit.cirro.home.invoke

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.data.CollectionRepository
import com.nevoit.cirro.data.model.ArtistVideo
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.QueueSource
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.albumDisplayTitle
import com.nevoit.cirro.data.model.hasPendingInserts
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.OpenCollectionFromCaller
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.dataOrNull
import com.nevoit.cirro.library.AlbumGridMinSize
import com.nevoit.cirro.ui.PageBackButton
import com.nevoit.cirro.ui.PlaybackButtons
import com.nevoit.cirro.library.LibrarySongMenuContent
import com.nevoit.cirro.ui.StatusText
import com.nevoit.cirro.ui.LoadFailure
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.playback.PlaybackConnection
import com.nevoit.cirro.playback.rememberIsCurrentSong
import com.nevoit.cirro.ui.BottomShade
import com.nevoit.cirro.ui.CollectionCard
import com.nevoit.cirro.ui.ItemPosition
import com.nevoit.cirro.ui.SongMenuViewModel
import com.nevoit.cirro.ui.TopShade
import com.nevoit.cirro.ui.TopShadeContentHeight
import com.nevoit.cirro.ui.rememberTopShadeAlpha
import com.nevoit.cirro.ui.xiaomiListTopBlur
import com.nevoit.cirro.ui.TrackRow
import com.nevoit.cirro.ui.rememberCoverRequest
import com.nevoit.cirro.ui.resolvePosition
import com.nevoit.cirro.ui.roundedShape
import com.nevoit.kinetic.layout.KineticLazyVerticalGrid
import com.nevoit.kinetic.layout.overscroll.rememberOffsetOverscrollEffect
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.PageHeader
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.core.layout.rememberNavigationTailPadding
import com.nevoit.material.core.layout.rememberOverlayScrollIndicatorSpec
import com.nevoit.material.theme.MaterialTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

/** 艺人页标题点进去的那几页。 */
@Serializable
enum class ArtistShelfSection {
    SONGS,
    ALBUMS,
    SINGLES,
    VIDEOS,
}

private val VideoThumbHeight = 84.dp
private val VideoThumbWidth = VideoThumbHeight * 16f / 9f

/**
 * 艺人页某一块的「全部」页。
 *
 * 数据全从 [CollectionRepository] 的艺人缓存里拿（艺人页刚拉过一次，进来基本零请求）。
 * 配色就是普通页面那一套——不跟艺人页的封面种子走。
 */
@Composable
fun BoxScope.ArtistShelfRoute(
    artistId: Long,
    artistName: String,
    section: ArtistShelfSection,
    onBack: () -> Unit,
    onOpenCollection: OpenCollection,
    onOpenCard: OpenCollectionFromCaller? = null,
) {
    val viewModel: ArtistShelfViewModel = koinViewModel {
        parametersOf(artistId, section)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val background = MaterialTheme.colors.pageBackground
    val content = MaterialTheme.colors.content
    val contentVariant = MaterialTheme.colors.contentVariant
    val itemBackground = MaterialTheme.colors.cardBackground

    when (section) {
        ArtistShelfSection.SONGS -> {
            val albumsById = remember(state.albums) { state.albums.dataOrNull.orEmpty().associateBy { it.id } }
            SongShelf(
                songsSection = state.songs,
                title = "歌曲排行",
                source = QueueSource(CollectionKind.ARTIST, artistId.toString(), title = artistName),
                background = background,
                content = content,
                contentVariant = contentVariant,
                itemBackground = itemBackground,
                onRetry = viewModel::load,
                onOpenCollection = onOpenCollection,
                onBack = onBack,
                showArtist = false,
                subtitle = { song -> rankingSubtitle(song, albumsById[song.albumId]) },
            )
        }

        ArtistShelfSection.ALBUMS, ArtistShelfSection.SINGLES -> CollectionShelf(
            title = if (section == ArtistShelfSection.ALBUMS) "专辑" else "单曲与EP",
            collections = state.albums.mapData { list ->
                if (section == ArtistShelfSection.ALBUMS) list.filterNot { it.isSingleOrEp() }
                else list.filter { it.isSingleOrEp() }
            },
            background = background,
            onRetry = viewModel::load,
            onOpenCollection = onOpenCollection,
            onOpenCard = onOpenCard,
            onBack = onBack,
        )

        ArtistShelfSection.VIDEOS -> VideoShelf(
            videos = state.videos,
            artistName = artistName,
            background = background,
            content = content,
            contentVariant = contentVariant,
            itemBackground = itemBackground,
            onRetry = viewModel::load,
            onBack = onBack,
        )
    }
}

/**
 * 艺人页几块的数据。一个页面只查自己那一块，副标题要的「年份 / 单曲后缀」由作品列表补齐。
 */
class ArtistShelfViewModel(
    private val repository: CollectionRepository,
    private val artistId: Long,
    private val section: ArtistShelfSection,
) : ViewModel() {

    data class UiState(
        val songs: Section<List<Song>> = Section.Loading,
        val albums: Section<List<CollectionInfo>> = Section.Loading,
        val videos: Section<List<ArtistVideo>> = Section.Loading,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            when (section) {
                // 排行的第二行是「专辑 · 年份」，作品列表也得要（同一份缓存，不额外打请求）
                ArtistShelfSection.SONGS -> {
                    val albums = async { repository.artistAlbums(artistId) }
                    val songs = repository.tracks(CollectionKind.ARTIST, artistId)
                    _state.update {
                        it.copy(songs = songs.toSection(), albums = albums.await().toSection())
                    }
                }

                ArtistShelfSection.ALBUMS, ArtistShelfSection.SINGLES ->
                    _state.update {
                        it.copy(
                            albums = repository.artistAlbums(artistId).toSection()
                        )
                    }

                ArtistShelfSection.VIDEOS ->
                    _state.update {
                        it.copy(
                            videos = repository.artistVideos(artistId).toSection()
                        )
                    }
            }
        }
    }

    private fun <T> Result<T>.toSection(): Section<T> = fold(
        onSuccess = { Section.Ready(it) },
        onFailure = { Section.Failed(it.message.orEmpty().ifEmpty { "加载失败" }) },
    )
}

@Composable
internal fun BoxScope.SongShelf(
    songsSection: Section<List<Song>>,
    title: String,
    source: QueueSource,
    background: Color,
    content: Color,
    contentVariant: Color,
    itemBackground: Color,
    onRetry: () -> Unit,
    onOpenCollection: OpenCollection,
    onBack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    showPlaybackButtons: Boolean = true,
    showArtist: Boolean = true,
    subtitle: ((Song) -> String?)? = null,
    backLabel: String = "返回资料库",
    contentRevealed: Boolean = true,
    showPlayAll: Boolean = showPlaybackButtons,
    showShuffle: Boolean = showPlaybackButtons,
    header: LazyListScope.() -> Unit = {},
    footer: LazyListScope.() -> Unit = {},
) {
    val songs = songsSection.dataOrNull.orEmpty()
    val playback = koinInject<PlaybackConnection>()
    val menu: SongMenuViewModel = koinViewModel()
    val context = LocalContext.current
    val queueActions by remember(playback) {
        playback.queue.map { it.entries.isNotEmpty() to it.hasPendingInserts }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false to false)
    LaunchedEffect(menu) {
        menu.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    val shadeAlpha = rememberTopShadeAlpha(listState)
    VerticalStack(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .xiaomiListTopBlur(TopShadeContentHeight, ColorProducer { background }) { shadeAlpha.value },
    ) {
        item(key = "title") {
            PageHeader(
                title = title,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        if (!contentRevealed) return@VerticalStack
        header()

        if (songsSection is Section.Failed) {
            item(key = "error") {
                LoadFailure(onRetry, Modifier.animateItem(tween(200), null, tween(200)).padding(horizontal = 24.dp))
            }
        }
        if (showPlayAll || showShuffle) item(key = "play") {
            Column(Modifier.padding(horizontal = 12.dp)) {
                PlaybackButtons(
                    showPlayAll = showPlayAll,
                    showShuffle = showShuffle,
                    enabled = songs.isNotEmpty(),
                    onPlay = { if (songs.isNotEmpty()) playback.playSongs(songs, 0, source) },
                    onShuffle = {
                        // 跟资料库一致：整份列表入队 + 随机那一轴打开（乱序在 playQueueOf 里做）
                        if (songs.isNotEmpty()) {
                            playback.playSongs(songs, 0, source, shuffle = true)
                        }
                    },
                )
                VGap(24.dp)
            }
        }
        if (songs.isEmpty() && songsSection is Section.Ready) {
            item(key = "empty") {
                StatusText(
                    "暂无歌曲",
                    Modifier.animateItem(tween(200), null, tween(200)),
                )
            }
        }
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            val play = { playback.playSongs(songs, index, source) }
            TrackRow(
                song = song,
                modifier = Modifier.animateItem(tween(200), null, tween(200)),
                backgroundColor = itemBackground,
                showArtist = showArtist,
                index = null,
                position = resolvePosition(songs.size, index),
                isPlaying = rememberIsCurrentSong(song.id),
                content = content,
                contentVariant = contentVariant,
                starColor = MaterialTheme.colors.primary,
                subtitle = subtitle?.invoke(song),
                onClick = play,
                menuContent = {
                    LibrarySongMenuContent(
                        song,
                        source,
                        playback,
                        menu,
                        queueActions,
                        onOpenCollection,
                        play
                    )
                },
            )
            if (index < songs.lastIndex) VGap(4.dp)
        }
        footer()
    }
    TopShade(
        color = background,
        alpha = { shadeAlpha.value },
        modifier = Modifier.height(TopShadeContentHeight),
    )
    BottomShade(color = background)
    PageBackButton(onBack = onBack, label = backLabel)
}

@Composable
internal fun BoxScope.CollectionShelf(
    title: String,
    collections: Section<List<CollectionInfo>>,
    background: Color,
    onRetry: () -> Unit,
    onOpenCollection: OpenCollection,
    onOpenCard: OpenCollectionFromCaller?,
    onBack: () -> Unit,
    gridState: LazyGridState = rememberLazyGridState(),
    backLabel: String = "返回资料库",
    contentRevealed: Boolean = true,
    showSubtitle: Boolean = true,
    header: LazyGridScope.() -> Unit = {},
    footer: LazyGridScope.() -> Unit = {},
) {
    val list = collections.dataOrNull.orEmpty()
    val palette = koinInject<CoverPalette>()

    val tailPadding = rememberNavigationTailPadding()
    val overscrollEffect = rememberOffsetOverscrollEffect(gridState)
    val scrollIndicator = rememberOverlayScrollIndicatorSpec(tailPadding)

    val shadeAlpha = rememberTopShadeAlpha(gridState)
    KineticLazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(AlbumGridMinSize),
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .xiaomiListTopBlur(TopShadeContentHeight, ColorProducer { background }) { shadeAlpha.value },
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = tailPadding),
        overscrollEffect = overscrollEffect,
        scrollIndicator = scrollIndicator,
    ) {
        item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
            PageHeader(
                title = title,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
        if (!contentRevealed) return@KineticLazyVerticalGrid
        header()

        if (collections is Section.Failed) item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
            LoadFailure(onRetry, Modifier.animateItem(tween(200), null, tween(200)).padding(horizontal = 24.dp))
        }
        if (list.isEmpty() && collections is Section.Ready) item(
            key = "empty",
            span = { GridItemSpan(maxLineSpan) },
        ) {
            StatusText(
                "暂无内容",
                Modifier.animateItem(tween(200), null, tween(200)),
            )
        }
        items(list, key = { "${it.kind}:${it.id}" }) { entry ->
            LaunchedEffect(entry.cover) { palette.prefetch(entry.cover) }
            val name = if (entry.kind == CollectionKind.ALBUM) {
                albumDisplayTitle(entry.title, entry.albumType)
            } else entry.title
            Column(Modifier.animateItem(tween(200), null, tween(200)).padding(horizontal = 6.dp)) {
                CollectionCard(
                    title = name,
                    explicit = entry.explicit,
                    subtitle = if (showSubtitle) entry.author else null,
                    model = rememberCoverRequest(entry.cover),
                    onClick = {
                        onOpenCollection(
                            entry.kind, entry.id, name, entry.cover, entry.author, entry.explicit,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    indication = DimIndication(),
                    callerKey = Triple("collection-shelf:$title", entry.kind, entry.id),
                    onClickFromCaller = onOpenCard?.let { open ->
                        { caller ->
                            open(
                                entry.kind, entry.id, name, entry.cover, entry.author, caller, entry.explicit,
                            )
                        }
                    },
                )
                VGap(16.dp)
            }
        }
        footer()
    }
    TopShade(
        color = background,
        alpha = { shadeAlpha.value },
        modifier = Modifier.height(TopShadeContentHeight),
    )
    BottomShade(color = background)
    PageBackButton(onBack = onBack, label = backLabel)
}

/** 音乐视频：左 16:9 缩略图 + 右信息。 */
@Composable
private fun BoxScope.VideoShelf(
    videos: Section<List<ArtistVideo>>,
    artistName: String,
    background: Color,
    content: Color,
    contentVariant: Color,
    itemBackground: Color,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val list = videos.dataOrNull.orEmpty()
    val listState = rememberLazyListState()
    val shadeAlpha = rememberTopShadeAlpha(listState)

    VerticalStack(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .xiaomiListTopBlur(TopShadeContentHeight, ColorProducer { background }) { shadeAlpha.value },
    ) {
        item(key = "title") {
            PageHeader(
                title = "音乐视频",
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        if (videos is Section.Failed) {
            item(key = "error") { LoadFailure(onRetry) }
        }
        if (list.isEmpty() && videos !is Section.Failed) {
            item(key = "empty") {
                StatusText(if (videos is Section.Ready) "暂无视频" else "正在加载…")
            }
        }
        itemsIndexed(list, key = { _, video -> video.id }) { index, video ->
            VideoRow(
                video = video,
                position = resolvePosition(list.size, index),
                background = itemBackground,
                content = content,
                contentVariant = contentVariant,
            )
            if (index < list.lastIndex) VGap(4.dp)
        }
    }
    TopShade(
        color = background,
        alpha = { shadeAlpha.value },
        modifier = Modifier.height(TopShadeContentHeight),
    )
    BottomShade(color = background)
    PageBackButton(onBack = onBack, label = "返回资料库")
}

@Composable
private fun VideoRow(
    video: ArtistVideo,
    position: ItemPosition,
    background: Color,
    content: Color,
    contentVariant: Color,
) {
    val playback = koinInject<PlaybackConnection>()
    val meta = listOfNotNull(
        playCountText(video.playCount),
        formatDuration(video.durationMs).ifEmpty { null },
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .heightIn(min = VideoThumbHeight + 24.dp)
            .clip(position.roundedShape())
            .background(background)
            .clickable { playback.playMv(video) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = rememberCoverRequest(video.cover),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(VideoThumbWidth)
                .height(VideoThumbHeight)
                .clip(RoundedRectangle(8.dp)),
        )
        HGap()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.type.body,
                color = content,
                maxLines = 2,
            )
            if (meta.isNotEmpty()) {
                VGap(2.dp)
                Text(
                    text = meta,
                    style = MaterialTheme.type.subHeadline2,
                    color = contentVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun playCountText(count: Long): String? = when {
    count >= 100_000_000 -> "${count / 100_000_000} 亿次播放"
    count >= 10_000 -> "${count / 10_000} 万次播放"
    count > 0 -> "$count 次播放"
    else -> null
}
