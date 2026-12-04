package com.nevoit.cirro.explore

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.DiscoveryBanner
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.data.model.MusicGenre
import com.nevoit.cirro.detail.ContentBlockView
import com.nevoit.cirro.home.OpenDisplayPage
import com.nevoit.material.navigation.NavigationCaller
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.OpenCollectionFromCaller
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.dataOrNull
import com.nevoit.cirro.playback.PlaybackConnection
import com.nevoit.cirro.ui.LoadFailure
import com.nevoit.cirro.ui.LoadingMore
import com.nevoit.cirro.ui.TopShade
import com.nevoit.cirro.ui.TopShadeContentHeight
import com.nevoit.cirro.ui.xiaomiListTopBlur
import com.nevoit.cirro.ui.rememberCoverRequest
import com.nevoit.cirro.ui.rememberTopShadeAlpha
import com.nevoit.kinetic.layout.KineticLazyHorizontalPager
import com.nevoit.kinetic.layout.overscroll.rememberOffsetOverscrollEffect
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.component.PageHeader
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.core.layout.isScrolledPast
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Springs
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun ExploreRoute(
    session: Session,
    visible: Boolean,
    onOpenCollection: OpenCollection,
    onOpenCard: OpenCollectionFromCaller,
    onOpenDisplayPage: OpenDisplayPage,
    onOpenGenre: (MusicGenre, NavigationCaller) -> Unit,
) {
    val viewModel = koinViewModel<ExploreViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val owner = when (session) {
        Session.Unknown -> null
        Session.Offline -> state.owner
        Session.LoggedOut -> 0L
        is Session.LoggedIn -> session.profile.userId.takeIf { it > 0 }
    }
    val size = LocalWindowInfo.current.containerDpSize
    LaunchedEffect(visible, owner, size, session == Session.Offline) {
        if (visible && owner != null && session != Session.Offline && size.width > 0.dp && size.height > 0.dp) {
            viewModel.load(owner, size.width.value, size.height.value)
        }
    }
    val feed = state.feed.takeIf { owner != null && state.owner == owner }
    val page = feed?.dataOrNull
    val listState = rememberLazyListState()
    LaunchedEffect(viewModel, owner, visible, session == Session.Offline) {
        if (owner == null || !visible || session == Session.Offline) return@LaunchedEffect
        snapshotFlow {
            val current = state
            val layout = listState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()
            current.feed.dataOrNull?.continuation?.takeIf {
                current.owner == owner && !current.loadingMore && !current.loadMoreFailed &&
                        last != null && layout.totalItemsCount - last.index <= 2
            }
        }.collect { continuation ->
            if (continuation != null) viewModel.loadMore(owner)
        }
    }
    val scrolled by listState.isScrolledPast(0.dp)
    val shade = rememberTopShadeAlpha(scrolled)
    val playback = koinInject<PlaybackConnection>()
    Box(Modifier.fillMaxSize()) {
        VerticalStack(
            state = listState,
            modifier = Modifier.fillMaxSize().xiaomiListTopBlur { shade.value },
        ) {
            item(key = "explore-title") {
                PageHeader(title = page?.title ?: "探索", modifier = Modifier.padding(horizontal = 12.dp))
            }
            if (feed is Section.Failed && owner != null) {
                item(key = "explore-error") {
                    LoadFailure({
                        viewModel.load(
                            owner,
                            size.width.value,
                            size.height.value,
                            retry = true
                        )
                    })
                }
            }
            items(page?.blocks.orEmpty(), key = { "block:${it.key}" }) { block ->
                key(owner) { ContentBlockView(
                    block = block,
                    onRetry = { failed -> if (owner != null) viewModel.retryBlock(failed, owner, size.width.value, size.height.value) },
                    onOpenDisplayPage = onOpenDisplayPage,
                    onOpenCard = onOpenCard,
                    onOpenCollection = onOpenCollection,
                    onPlay = { songs, index, source, resolve -> viewModel.playSongs(playback, songs, index, source, resolve) },
                    onOpenGenre = onOpenGenre,
                    visible = visible,
                    modifier = Modifier.animateItem(tween(200), null, tween(200)),
                ) }
            }
            if (page != null && owner != null) {
                when {
                    state.loadingMore -> item(key = "explore-paging") {
                        LoadingMore(Modifier.animateItem(tween(200), null, tween(200)))
                    }

                    state.loadMoreFailed -> item(key = "explore-paging-error") {
                        LoadFailure(
                            onRetry = { viewModel.loadMore(owner) },
                            modifier = Modifier
                                .animateItem(tween(200), null, tween(200))
                                .padding(horizontal = 24.dp),
                        )
                    }
                }
            }
        }
        TopShade(
            color = MaterialTheme.colors.pageBackground,
            alpha = { shade.value * 0.5f },
            modifier = Modifier.height(TopShadeContentHeight),
            fadeStart = 0f,
        )
    }
}

@Composable
internal fun DiscoveryBannerPager(
    banners: List<DiscoveryBanner>,
    visible: Boolean,
    onOpenCollection: OpenCollection,
) {
    val pager = rememberPagerState(pageCount = { banners.size })
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, visible, dragged, pager.settledPage, banners.size) {
        if (visible && !dragged && banners.size > 1) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(5_000.milliseconds)
                if (!pager.isScrollInProgress) {
                    pager.animateScrollToPage(
                        (pager.currentPage + 1) % banners.size,
                        animationSpec = Springs.smooth(400)
                    )
                }
            }
        }
    }
    val playback = koinInject<PlaybackConnection>()
    KineticLazyHorizontalPager(
        state = pager,
        contentPadding = PaddingValues(horizontal = 12.dp),
        pageSpacing = 12.dp,
        overscrollEffect = rememberOffsetOverscrollEffect(pager),
        scrollIndicator = null,
        key = { banners[it].image },
        modifier = Modifier
    ) { index ->
        val banner = banners[index]
        val kind = when (banner.targetKind) {
            "album" -> CollectionKind.ALBUM
            "playlist" -> CollectionKind.PLAYLIST
            else -> null
        }
        AsyncImage(
            model = rememberCoverRequest(banner.image),
            contentDescription = banner.label.ifBlank { "音乐推荐" },
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .cornerMaskClip(RoundedRectangle(20.dp))
                .clickable(role = Role.Button) {
                    when {
                        kind != null -> onOpenCollection(
                            kind,
                            banner.targetId,
                            banner.mainTitle.ifBlank { banner.name },
                            "",
                            "",
                            false,
                        )

                        banner.targetKind == "song" -> playback.playSong(banner.targetId)
                    }
                },
        )
    }
    VGap()
    if (banners.size > 1) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            banners.indices.forEach { index ->
                val color =
                    MaterialTheme.colors.content.copy(alpha = if (pager.currentPage == index) 0.8f else 0.2f)
                Box(
                    Modifier
                        .size(5.dp)
                        .background(color, CircleShape)
                )
            }
        }
    }
}
