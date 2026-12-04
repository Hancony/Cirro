package com.nevoit.cirro.search

import android.widget.Toast
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.UiSettingsStore
import com.nevoit.cirro.data.model.ArtistVideo
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.MusicGenre
import com.nevoit.cirro.data.model.QueueSource
import com.nevoit.cirro.data.model.SearchCandidate
import com.nevoit.cirro.data.model.albumDisplayTitle
import com.nevoit.cirro.data.model.hasPendingInserts
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.OpenLibraryAlbum
import com.nevoit.cirro.ui.CoverImage
import com.nevoit.cirro.library.LibrarySongMenuContent
import com.nevoit.cirro.ui.StatusText
import com.nevoit.cirro.ui.LoadFailure
import com.nevoit.cirro.ui.LoadingMore
import com.nevoit.cirro.playback.PlaybackConnection
import com.nevoit.cirro.playback.rememberIsCurrentSong
import com.nevoit.cirro.ui.ExplicitText
import com.nevoit.cirro.ui.GroupedRow
import com.nevoit.cirro.ui.ItemPosition
import com.nevoit.cirro.ui.SongMenuViewModel
import com.nevoit.cirro.ui.TrackRow
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.navigation.NavigationCaller
import com.nevoit.material.theme.MaterialTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

private val SearchCoverSize = 48.dp

@Composable
internal fun SearchRoute(
    presentation: SearchPresentation,
    visible: Boolean,
    onOpenCollection: OpenCollection,
    onOpenLibraryAlbum: OpenLibraryAlbum,
    onOpenGenre: (MusicGenre, NavigationCaller) -> Unit,
) {
    val viewModel = koinViewModel<SearchViewModel>()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val browse by viewModel.browse.collectAsStateWithLifecycle()
    val uiSettings = koinInject<UiSettingsStore>()
    val listBlurEnabled by uiSettings.listBlurEnabled.collectAsStateWithLifecycle()
    val playback = koinInject<PlaybackConnection>()
    val menu = koinViewModel<SongMenuViewModel>()
    val queueActions by remember(playback) {
        playback.queue.map { it.entries.isNotEmpty() to it.hasPendingInserts }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false to false)
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val query = presentation.input.text
    val scope = presentation.scope
    val source =
        remember(query, scope) {
            QueueSource(title = if (query.isBlank()) "搜索历史" else "${presentation.scopeTitle}搜索：${query.trim()}")
        }
    val current = result.takeIf {
        it.request.query == query && it.request.scope == scope && it.request.active &&
                it.request.submitted == presentation.submitted && it.request.submission == presentation.submission &&
                it.request.category == presentation.category
    }
    LaunchedEffect(presentation.scope, presentation.configuration) {
        presentation.category = presentation.configuration.option(presentation.category).kind
    }
    val candidateItems = remember(current?.candidates, query, presentation.submitted) {
        current?.candidates?.let {
            if (presentation.submitted) it.orderedItems() else it.suggestionItems(query)
        }.orEmpty()
    }
    val displayedItems = remember(history, candidateItems, query, current?.candidates?.keywords) {
        if (query.isBlank()) history
        else current?.candidates?.keywords.orEmpty().take(3)
            .map { SearchCandidate.Keyword(it) } + candidateItems
    }
    LaunchedEffect(
        query,
        scope,
        presentation.active,
        visible,
        presentation.submitted,
        presentation.submission,
        presentation.category,
    ) {
        if (visible) {
            viewModel.search(
                query,
                scope,
                presentation.active,
                presentation.submitted,
                presentation.submission,
                presentation.category,
            )
        }
    }
    LaunchedEffect(menu) {
        menu.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val rememberQuery = { viewModel.rememberQuery(presentation.input.text) }
    val submit = {
        if (presentation.submit()) {
            rememberQuery()
            focus.clearFocus()
            keyboard?.hide()
        }
    }
    val listState = rememberLazyGridState()
    val homeState = rememberLazyGridState()
    LaunchedEffect(visible, presentation.active) {
        viewModel.showBrowse(visible && !presentation.active)
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.showBrowse(false) }
    }
    var resetScroll by rememberSaveable(
        query,
        scope,
        presentation.submission,
        presentation.category
    ) {
        mutableStateOf(true)
    }
    LaunchedEffect(
        query,
        scope,
        presentation.active,
        presentation.submission,
        presentation.category,
    ) {
        if (presentation.active && resetScroll) {
            listState.scrollToItem(0)
            resetScroll = false
        }
    }
    LaunchedEffect(listState, visible, presentation.active, current?.request) {
        val request = current?.request ?: return@LaunchedEffect
        if (!visible || !presentation.active || !request.submitted || request.scope != SearchScope.NETEASE) {
            return@LaunchedEffect
        }
        snapshotFlow {
            val page = result
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index
            if (page.request == request && !page.loading && !page.loadingMore &&
                page.moreMessage == null && page.hasMore && lastVisible != null &&
                lastVisible >= layout.totalItemsCount - 1 - 5
            ) page.nextCursor to page.nextOffsets else null
        }.collect { nextPage ->
            if (nextPage != null) viewModel.loadMore()
        }
    }
    val itemFadeOut = if (presentation.active) tween<Float>(200) else null
    SearchLayout(
        presentation,
        visible,
        onSubmit = submit,
        listState = listState,
        blurEnabled = listBlurEnabled,
        homeState = homeState,
        homeContent = { opacity ->
            items(browse.genres, key = { it.id }, contentType = { "genre-card" }) { genre ->
                SearchBrowseCard(
                    title = genre.name,
                    cover = genre.cover,
                    callerKey = "search-genre:${genre.id}",
                    onClickFromCaller = { caller -> onOpenGenre(genre, caller) },
                    modifier = Modifier
                        .animateItem(tween(200), null, tween(200))
                        .graphicsLayer { alpha = opacity() },
                )
            }
            if (browse.message != null) {
                item(key = "browse-error", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier
                            .animateItem(tween(200), null, tween(200))
                            .graphicsLayer { alpha = opacity() }) {
                        LoadFailure(viewModel::retryBrowse)
                    }
                }
            }
        },
    ) {
        if (query.isBlank() && history.isNotEmpty()) {
            item(key = "history-title") {
                Row(
                    Modifier
                        .animateItem(tween(200), null, itemFadeOut)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("搜索历史", style = MaterialTheme.type.bodyEmphasized)
                    if (history.isNotEmpty()) Text(
                        "清除",
                        style = MaterialTheme.type.subHeadline,
                        color = MaterialTheme.colors.primary,
                        modifier = Modifier.clickable(
                            interactionSource = null,
                            indication = AlphaIndication(),
                            role = Role.Button,
                            onClick = viewModel::clearHistory,
                        ),
                    )
                }
            }
        }
        if (query.isNotBlank()) {
            if (current?.message != null) {
                item(key = "message") {
                    Box(Modifier.animateItem(tween(200), null, itemFadeOut)) {
                        LoadFailure(viewModel::retry)
                    }
                }
            }
            val candidates = current?.candidates
            if (presentation.submitted && candidates != null && candidates.isEmpty &&
                !current.loading && current.message == null
            ) {
                item(key = "empty") {
                    Box(Modifier.animateItem(tween(200), null, itemFadeOut)) {
                        StatusText("没有找到相关内容")
                    }
                }
            }
        }
        itemsIndexed(
            displayedItems,
            key = { _, candidate -> candidate.key },
            contentType = { _, candidate ->
                when (candidate) {
                    is SearchCandidate.Keyword -> "keyword"
                    is SearchCandidate.Track -> "song"
                    is SearchCandidate.Collection -> "collection"
                    is SearchCandidate.Video -> "video"
                }
            },
        ) { index, candidate ->
            val firstInGroup = index == 0 || displayedItems[index - 1] is SearchCandidate.Keyword
            val lastInGroup =
                index == displayedItems.lastIndex || displayedItems[index + 1] is SearchCandidate.Keyword
            val position = when {
                firstInGroup && lastInGroup -> ItemPosition.Single
                firstInGroup -> ItemPosition.First
                lastInGroup -> ItemPosition.Last
                else -> ItemPosition.Middle
            }
            Column(Modifier.animateItem(tween(200), null, itemFadeOut)) {
                if (index > 0 &&
                    (displayedItems[index - 1] is SearchCandidate.Keyword) != (candidate is SearchCandidate.Keyword)
                ) VGap(4.dp)
                when (candidate) {
                    is SearchCandidate.Video -> SearchVideoRow(candidate.video, position) {
                        viewModel.rememberItem(candidate)
                        keyboard?.hide()
                        playback.playMv(candidate.video)
                    }

                    is SearchCandidate.Keyword -> SearchKeywordRow(
                        keyword = candidate.text,
                        onClick = {
                            presentation.useKeyword(candidate.text)
                            submit()
                        },
                    )

                    is SearchCandidate.Track -> {
                        val song = candidate.song
                        val play = {
                            viewModel.rememberItem(candidate)
                            keyboard?.hide()
                            playback.playSongs(
                                songs = listOf(song),
                                startIndex = 0,
                                source = source,
                                enableInfinite = true,
                            )
                        }
                        TrackRow(
                            song,
                            MaterialTheme.colors.cardBackground,
                            showArtist = true,
                            index = null,
                            position = position,
                            isPlaying = rememberIsCurrentSong(song.id),
                            content = MaterialTheme.colors.content,
                            contentVariant = MaterialTheme.colors.contentVariant,
                            subtitle = listOf("歌曲", song.artistText).filter { it.isNotBlank() }
                                .joinToString(" · "),
                            starColor = MaterialTheme.colors.primary,
                            coverSize = SearchCoverSize,
                            coverVerticalPadding = 12.dp,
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
                    }

                    is SearchCandidate.Collection -> {
                        val info = candidate.info
                        SearchCollectionRow(info, position) {
                            viewModel.rememberItem(candidate)
                            keyboard?.hide()
                            if (scope == SearchScope.LIBRARY && info.kind == CollectionKind.ALBUM) {
                                onOpenLibraryAlbum(
                                    info.id,
                                    info.title,
                                    info.cover,
                                    info.author,
                                    info.explicit
                                )
                            } else onOpenCollection(
                                info.kind,
                                info.id,
                                info.title,
                                info.cover,
                                info.author,
                                info.explicit,
                            )
                        }
                    }
                }
                if (candidate !is SearchCandidate.Keyword && !lastInGroup) VGap(4.dp)
            }
        }
        if (query.isNotBlank()) {
            if (current?.loadingMore == true) item(key = "loading-more") {
                LoadingMore(Modifier.animateItem(tween(200), null, itemFadeOut))
            } else if (current?.moreMessage != null) item(key = "more-error") {
                LoadFailure(
                    onRetry = viewModel::loadMore,
                    modifier = Modifier
                        .animateItem(tween(200), null, itemFadeOut)
                        .padding(horizontal = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchVideoRow(video: ArtistVideo, position: ItemPosition, onClick: () -> Unit) {
    val colors = MaterialTheme.colors
    GroupedRow(
        position = position,
        onClick = onClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Box(
            Modifier
                .width(SearchCoverSize * (16f / 9f))
                .height(SearchCoverSize)
                .clip(RoundedRectangle(8.dp))
                .background(colors.iconButtonBackground),
            contentAlignment = Alignment.Center,
        ) {
            if (video.cover.isNotBlank()) CoverImage(video.cover, Modifier.matchParentSize())
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                video.title,
                style = MaterialTheme.type.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val duration = video.durationMs / 1000
            Text(
                listOf(
                    "音乐视频",
                    video.artist,
                    if (duration > 0) "%d:%02d".format(duration / 60, duration % 60) else ""
                )
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.type.subHeadline,
                color = colors.contentVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchKeywordRow(keyword: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .heightIn(min = 52.dp)
            .clickable(
                onClick = onClick,
                interactionSource = null,
                indication = DimIndication(shape = Capsule())
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.magnifyingglass),
            null,
            tint = MaterialTheme.colors.contentVariant,
            modifier = Modifier.size(24.dp),
        )
        HGap()
        Text(
            keyword, style = MaterialTheme.type.body, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 16.dp),
        )
    }
}

@Composable
private fun SearchCollectionRow(info: CollectionInfo, position: ItemPosition, onClick: () -> Unit) {
    val palette = koinInject<com.nevoit.cirro.palette.CoverPalette>()
    LaunchedEffect(palette, info.cover) { palette.prefetch(info.cover) }
    val colors = MaterialTheme.colors
    val artist = info.kind == CollectionKind.ARTIST
    val type = when (info.kind) {
        CollectionKind.ARTIST -> "艺人"
        CollectionKind.ALBUM -> "专辑"
        else -> "歌单"
    }
    val icon = when (info.kind) {
        CollectionKind.ARTIST -> R.drawable.microphone_stand
        CollectionKind.ALBUM -> R.drawable.album
        else -> R.drawable.music_note_list
    }
    GroupedRow(
        position = position,
        onClick = onClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Box(
            Modifier
                .size(SearchCoverSize)
                .clip(if (artist) Capsule() else RoundedRectangle(8.dp))
                .background(colors.iconButtonBackground), contentAlignment = Alignment.Center
        ) {
            if (info.cover.isNotBlank()) CoverImage(info.cover, Modifier.matchParentSize())
            else Icon(
                painterResource(icon),
                null,
                tint = colors.contentVariant,
                modifier = Modifier.size(24.dp)
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            ExplicitText(
                if (info.kind == CollectionKind.ALBUM) albumDisplayTitle(
                    info.title,
                    info.albumType
                ) else info.title,
                explicit = info.kind == CollectionKind.ALBUM && info.explicit,
                explicitColor = colors.contentVariant,
                style = MaterialTheme.type.body, maxLines = 1,
            )
            Text(
                listOf(type, info.author).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.type.subHeadline, color = colors.contentVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
