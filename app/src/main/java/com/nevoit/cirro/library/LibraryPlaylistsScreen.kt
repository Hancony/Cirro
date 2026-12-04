package com.nevoit.cirro.library

import com.nevoit.cirro.home.invoke

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.data.LibraryRepository
import com.nevoit.cirro.data.LibrarySortPage
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.data.model.forSession
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.ui.BottomShade
import com.nevoit.cirro.ui.CoverImage
import com.nevoit.cirro.ui.GroupedRow
import com.nevoit.cirro.ui.ListSearchFieldHeight
import com.nevoit.cirro.ui.PageBackButton
import com.nevoit.cirro.ui.StatusText
import com.nevoit.cirro.ui.ItemPosition
import com.nevoit.cirro.ui.TopShade
import com.nevoit.cirro.ui.TopShadeContentHeight
import com.nevoit.cirro.ui.rememberTopShadeAlpha
import com.nevoit.cirro.ui.xiaomiListTopBlur
import com.nevoit.cirro.ui.resolvePosition
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.PageHeader
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Springs
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@Composable
fun BoxScope.LibraryPlaylistsRoute(
    session: Session,
    onBack: () -> Unit,
    onOpenCollection: OpenCollection,
) {
    val repository = koinInject<LibraryRepository>()
    val library by repository.content.collectAsStateWithLifecycle()
    val content = library?.forSession(session)
    val loading by repository.loading.collectAsStateWithLifecycle()
    val viewModel = koinViewModel<LibraryViewModel>()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val playlists = content?.playlists.orEmpty()
    val listState = rememberLazyListState()
    val search = rememberLibrarySearch(
        content?.userId, content != null && session != Session.LoggedOut, listState,
    )
    val searchResult = rememberLibraryCollectionSearchResults(playlists, search.query, viewModel.collectionSearch)
    val visiblePlaylists = if (search.query.isBlank()) playlists else searchResult?.matches.orEmpty()

    val shadeHeight = TopShadeContentHeight + if (search.floating) 12.dp + ListSearchFieldHeight else 0.dp
    val shadeAlpha = rememberTopShadeAlpha(listState)
    VerticalStack(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .onGloballyPositioned(search.onListPositioned)
            .background(MaterialTheme.colors.pageBackground)
            .xiaomiListTopBlur(shadeHeight = shadeHeight) { shadeAlpha.value }
    ) {
        if (search.floating) item(key = "search-header-space") {
            Spacer(
                Modifier.animateItem(tween(200), Springs.crisp(), tween(200))
                    .statusBarsPadding().height(72.dp)
            )
        } else item(key = "title") {
            PageHeader(
                title = "播放列表",
                modifier = Modifier.animateItem(tween(200), Springs.crisp(), tween(200)).padding(horizontal = 12.dp),
            )
        }
        if (search.available) item(key = "search") {
            LibrarySearchInline(
                search,
                Modifier.animateItem(tween(200), Springs.crisp(), tween(200)).padding(horizontal = 12.dp),
            )
        }
        if (content == null) {
            item(key = "loading") {
                StatusText(if (session == Session.Offline) "恢复登录后加载资料库" else "正在加载资料库…")
            }
        } else {
            if (playlists.isEmpty()) item(key = "empty") {
                StatusText(if (loading) "正在加载播放列表…" else "暂无播放列表")
            }
        }
        itemsIndexed(visiblePlaylists, key = { _, playlist -> playlist.info.id }) { index, playlist ->
            LibraryPlaylistRow(
                playlist.info, resolvePosition(visiblePlaylists.size, index),
                modifier = Modifier.animateItem(tween(200), Springs.crisp(), tween(200)),
            ) {
                onOpenCollection(
                    playlist.info.kind,
                    playlist.info.id,
                    playlist.info.title,
                    playlist.info.cover,
                    playlist.info.author
                )
            }
            if (index < visiblePlaylists.lastIndex) VGap(4.dp)
        }
    }
    TopShade(
        color = MaterialTheme.colors.pageBackground,
        alpha = { shadeAlpha.value },
        modifier = Modifier.height(shadeHeight),
    )
    LibrarySearchOverlay(search)
    BottomShade(color = MaterialTheme.colors.pageBackground)
    PageBackButton(label = "返回资料库", onBack = { if (search.active) search.close() else onBack() })
    LibrarySortButton(LibrarySortPage.Playlists)
}

@Composable
private fun LibraryPlaylistRow(
    info: CollectionInfo,
    position: ItemPosition,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = koinInject<CoverPalette>()
    LaunchedEffect(info.cover) { palette.prefetch(info.cover) }
    GroupedRow(
        position = position,
        onClick = onClick,
        modifier = modifier,
    ) {
        CoverImage(
            cover = info.cover,
            modifier = Modifier
                .padding(12.dp)
                .clip(RoundedRectangle(8.dp))
                .size(56.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                info.title,
                style = MaterialTheme.type.body,
                color = MaterialTheme.colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                info.author,
                style = MaterialTheme.type.footnote,
                color = MaterialTheme.colors.contentVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HGap()
    }
}
