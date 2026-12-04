package com.nevoit.cirro.detail

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.albumDisplayTitle
import com.nevoit.cirro.home.OpenCollectionFromCaller
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.dataOrNull
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.ui.CollectionCard
import com.nevoit.cirro.ui.SectionTitle
import com.nevoit.cirro.ui.rememberAppleMusicFlingBehavior
import com.nevoit.cirro.ui.rememberCoverRequest
import com.nevoit.kinetic.layout.KineticLazyRow
import com.nevoit.kinetic.layout.overscroll.rememberOffsetOverscrollEffect
import com.nevoit.material.core.component.VGap
import com.nevoit.material.navigation.NavigationCaller
import com.nevoit.material.theme.tokens.Springs
import org.koin.compose.koinInject

/**
 * 区块标题：右边带一个箭头表示这块钱能点进「全部」。没有去处时传 null，
 * 箭头和点击一起去掉（专辑页那两块就是——它们没有对应的大页）。
 */
@Composable
internal fun RecommendationTitle(
    title: String,
    content: Color,
    contentVariant: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    SectionTitle(
        text = title,
        horizontalPadding = 16.dp,
        modifier = modifier,
        color = content,
        chevronColor = contentVariant,
        fontWeight = null,
        onClick = onClick,
    )
}

@Composable
internal fun LazyItemScope.AlbumWorksSection(
    title: String,
    albums: Section<List<CollectionInfo>>,
    content: Color,
    contentVariant: Color,
    onOpenAlbum: (CollectionInfo) -> Unit,
    onRetry: () -> Unit,
    onOpenAll: (() -> Unit)? = null,
    onOpenAlbumFromCaller: ((CollectionInfo, NavigationCaller) -> Unit)? = null,
    showSubtitle: Boolean = true,
) {
    val works = albums.dataOrNull.orEmpty()
    if (works.isEmpty() && albums !is Section.Failed || albums is Section.Failed) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateItem(tween(200), Springs.crisp(), tween(200))
    ) {
        VGap(36.dp)
        RecommendationTitle(title, content, contentVariant, onClick = onOpenAll)
        VGap()
        CollectionWorksRow(
            title, works, content, contentVariant, onOpenAlbum, onOpenAlbumFromCaller, showSubtitle,
        )
    }
}

@Composable
internal fun CollectionWorksRow(
    title: String,
    items: List<CollectionInfo>,
    content: Color,
    contentVariant: Color,
    onOpen: (CollectionInfo) -> Unit,
    onOpenFromCaller: ((CollectionInfo, NavigationCaller) -> Unit)? = null,
    showSubtitle: Boolean = true,
) {
    val rowState = rememberLazyListState()
    val itemWidth = 152.dp
    val itemSpacing = 12.dp
    val flingBehavior = rememberAppleMusicFlingBehavior(
        state = rowState,
        itemCount = items.size,
        itemWidth = itemWidth,
        itemSpacing = itemSpacing,
    )
    KineticLazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(itemSpacing),
        flingBehavior = flingBehavior,
        overscrollEffect = rememberOffsetOverscrollEffect(rowState),
        scrollIndicator = null,
        modifier = Modifier
            .fillMaxWidth()
            .then(flingBehavior.dragStartModifier),
    ) {
        items(items, key = { "${it.kind}:${it.id}" }) { item ->
            // 预取头图色，使详情页进场时可以从缓存直接取得。
            val palette = koinInject<CoverPalette>()
            LaunchedEffect(item.cover) {
                palette.prefetch(item.cover)
            }
            CollectionCard(
                title = item.worksDisplayTitle,
                explicit = item.explicit,
                subtitle = item.author.takeIf { showSubtitle },
                model = rememberCoverRequest(item.cover),
                contentColor = content,
                subtitleColor = contentVariant,
                onClick = { onOpen(item) },
                modifier = Modifier.width(itemWidth),
                callerKey = Triple("album-works:$title", item.kind, item.id),
                onClickFromCaller = onOpenFromCaller?.let { open ->
                    { caller -> open(item, caller) }
                },
            )
        }
    }
}

internal fun OpenCollectionFromCaller.openWork(item: CollectionInfo, caller: NavigationCaller) =
    invoke(item.kind, item.id, item.worksDisplayTitle, item.cover, item.author, caller, item.explicit)

private val CollectionInfo.worksDisplayTitle: String
    get() = if (kind == CollectionKind.ALBUM) albumDisplayTitle(title, albumType) else title
