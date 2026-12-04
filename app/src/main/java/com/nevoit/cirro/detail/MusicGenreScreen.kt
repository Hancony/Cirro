package com.nevoit.cirro.detail

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevoit.cirro.data.model.ContentState
import com.nevoit.cirro.data.model.PageBlockContent
import com.nevoit.cirro.data.model.MusicGenre
import com.nevoit.cirro.data.model.MusicGenrePage
import com.nevoit.cirro.data.model.QueueSource
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.OpenCollectionFromCaller
import com.nevoit.cirro.home.OpenDisplayPage
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.dataOrNull
import com.nevoit.cirro.ui.PageBackButton
import com.nevoit.cirro.ui.StatusText
import com.nevoit.cirro.playback.PlaybackConnection
import com.nevoit.cirro.search.SearchBrowseCard
import com.nevoit.cirro.ui.BottomShade
import com.nevoit.cirro.ui.LoadFailure
import com.nevoit.cirro.ui.LoadingMore
import com.nevoit.cirro.ui.ShelfSection
import com.nevoit.cirro.ui.TopShade
import com.nevoit.cirro.ui.TopShadeContentHeight
import com.nevoit.cirro.ui.rememberTopShadeAlpha
import com.nevoit.cirro.ui.xiaomiListTopBlur
import com.nevoit.kinetic.layout.KineticLazyVerticalGrid
import com.nevoit.kinetic.layout.overscroll.rememberOffsetOverscrollEffect
import com.nevoit.material.core.component.PageHeader
import com.nevoit.material.core.layout.rememberNavigationTailPadding
import com.nevoit.material.core.layout.rememberOverlayScrollIndicatorSpec
import com.nevoit.material.navigation.LocalPageTransitionState
import com.nevoit.material.navigation.NavigationCaller
import com.nevoit.material.theme.MaterialTheme
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Composable
internal fun BoxScope.MusicGenreRoute(
    genre: MusicGenre,
    onOpenGenre: (MusicGenre, NavigationCaller) -> Unit,
    onOpenDisplayPage: OpenDisplayPage,
    onOpenCollection: OpenCollectionFromCaller,
    onOpenCollectionPage: OpenCollection,
    onBack: () -> Unit,
) {
    val viewModel: MusicGenreViewModel = koinViewModel { parametersOf(genre) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback = koinInject<PlaybackConnection>()
    val colors = MaterialTheme.colors
    val gridState = rememberLazyGridState()
    val shadeAlpha = rememberTopShadeAlpha(gridState)
    val tail = rememberNavigationTailPadding()
    val contentRevealed = rememberGenreContentRevealed()

    KineticLazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground)
            .xiaomiListTopBlur(shadeHeight = TopShadeContentHeight) { shadeAlpha.value },
        contentPadding = PaddingValues(bottom = tail),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        overscrollEffect = rememberOffsetOverscrollEffect(gridState),
        scrollIndicator = rememberOverlayScrollIndicatorSpec(tail),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            PageHeader(title = state.dataOrNull?.title ?: genre.name, extraPadding = true)
        }
        if (!contentRevealed) return@KineticLazyVerticalGrid

        if (state is Section.Failed) {
            item(key = "page-error", span = { GridItemSpan(maxLineSpan) }) {
                LoadFailure(
                    onRetry = viewModel::load,
                    modifier = Modifier
                        .animateItem(tween(200), null, tween(200))
                        .padding(horizontal = 24.dp),
                )
            }
        }
        state.dataOrNull?.blocks?.forEach { block ->
            if (block.state != ContentState.Loading) {
                val genres = (block.content as? PageBlockContent.Genres)?.items
                if (genres != null && block.state == ContentState.Ready) {
                    if (genres.isNotEmpty()) {
                        item(key = "block:${block.key}", span = { GridItemSpan(maxLineSpan) }) {
                            ShelfSection(block.title, Modifier.animateItem(tween(200), null, tween(200)),
                                onOpen = block.destination?.let { target -> { onOpenDisplayPage(target.key, target.title) } })
                        }
                        itemsIndexed(genres, key = { _, child -> "block:${block.key}:genre:${child.id}" }) { index, child ->
                            SearchBrowseCard(
                                child.name, child.cover,
                                callerKey = "genre:${child.id}",
                                onClickFromCaller = { caller -> onOpenGenre(child, caller) },
                                modifier = Modifier.animateItem(tween(200), null, tween(200)).padding(
                                    start = if (index % 2 == 0) 12.dp else 0.dp,
                                    end = if (index % 2 == 0) 0.dp else 12.dp,
                                    bottom = 12.dp,
                                ),
                            )
                        }
                    }
                } else item(key = "block:${block.key}", span = { GridItemSpan(maxLineSpan) }) {
                    ContentBlockView(
                        block = block,
                        onRetry = viewModel::retry,
                        onOpenDisplayPage = onOpenDisplayPage,
                        onOpenCard = onOpenCollection,
                        onOpenCollection = onOpenCollectionPage,
                        onPlay = { songs, index, source, resolve -> viewModel.playSongs(playback, songs, index, source, resolve) },
                        onOpenGenre = onOpenGenre,
                        modifier = Modifier.animateItem(tween(200), null, tween(200)),
                    )
                }
            }
        }
    }
    TopShade(
        color = colors.pageBackground,
        alpha = { shadeAlpha.value },
        modifier = Modifier.height(TopShadeContentHeight),
    )
    BottomShade(color = colors.pageBackground)
    PageBackButton(onBack = onBack)
}

@Composable
internal fun BoxScope.MusicGenreShelfRoute(
    id: Long,
    name: String,
    shelf: MusicGenreShelf,
    onOpenCollection: OpenCollection,
    onOpenCard: OpenCollectionFromCaller,
    onBack: () -> Unit,
) {
    val viewModel: MusicGenreShelfViewModel = koinViewModel { parametersOf(id, shelf) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val colors = MaterialTheme.colors
    val showSongs = shelf == MusicGenreShelf.Songs
    val contentRevealed = rememberGenreContentRevealed()

    if (contentRevealed) LaunchedEffect(viewModel, showSongs, listState, gridState) {
        snapshotFlow {
            val cursor = state.page.dataOrNull?.nextCursor
            val remaining = if (showSongs) {
                val layout = listState.layoutInfo
                layout.visibleItemsInfo.lastOrNull()?.let { layout.totalItemsCount - it.index }
            } else {
                val layout = gridState.layoutInfo
                layout.visibleItemsInfo.lastOrNull()?.let { layout.totalItemsCount - it.index }
            }
            cursor.takeIf {
                !state.loadingMore && !state.loadMoreFailed && remaining != null && remaining <= 5
            }
        }.collect { cursor -> if (cursor != null) viewModel.loadMore() }
    }
    val page = state.page
    val showPaging = state.loadingMore || state.loadMoreFailed
    if (showSongs) {
        SongShelf(
            songsSection = remember(page) { page.items(MusicGenrePage::songs) },
            title = shelf.title,
            source = remember(name) { QueueSource(title = name) },
            background = colors.pageBackground,
            content = colors.content,
            contentVariant = colors.contentVariant,
            itemBackground = colors.cardBackground,
            onRetry = viewModel::load,
            onOpenCollection = onOpenCollection,
            onBack = onBack,
            listState = listState,
            showPlaybackButtons = false,
            backLabel = "返回曲风",
            contentRevealed = contentRevealed,
        ) {
            if (showPaging) item(key = "paging") {
                GenrePagingStatus(
                    state.loadingMore, viewModel::loadMore, Modifier.animateItem(tween(200), null, tween(200)),
                )
            }
        }
    } else {
        CollectionShelf(
            collections = remember(page) { page.items(MusicGenrePage::collections) },
            title = shelf.title,
            background = colors.pageBackground,
            onRetry = viewModel::load,
            onOpenCollection = onOpenCollection,
            onOpenCard = onOpenCard,
            onBack = onBack,
            gridState = gridState,
            backLabel = "返回曲风",
            contentRevealed = contentRevealed,
        ) {
            if (showPaging) item(key = "paging", span = { GridItemSpan(maxLineSpan) }) {
                GenrePagingStatus(
                    state.loadingMore, viewModel::loadMore, Modifier.animateItem(tween(200), null, tween(200)),
                )
            }
        }
    }
}

@Composable
private fun rememberGenreContentRevealed(): Boolean {
    val transition = LocalPageTransitionState.current
    var revealed by rememberSaveable { mutableStateOf(transition == null) }
    if (!revealed) LaunchedEffect(transition) {
        transition?.awaitNearlySettled()
        revealed = true
    }
    return revealed
}

@Composable
private fun GenrePagingStatus(loading: Boolean, onRetry: () -> Unit, modifier: Modifier) {
    if (loading) LoadingMore(modifier)
    else LoadFailure(onRetry, modifier.padding(horizontal = 24.dp))
}

private fun <T> Section<MusicGenrePage>.items(select: (MusicGenrePage) -> List<T>): Section<List<T>> =
    when (this) {
        Section.Loading -> Section.Loading
        is Section.Failed -> this
        is Section.Ready -> Section.Ready(select(data))
    }
