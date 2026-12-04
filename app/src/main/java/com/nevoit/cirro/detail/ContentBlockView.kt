package com.nevoit.cirro.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nevoit.cirro.data.model.ContentBlock
import com.nevoit.cirro.data.model.ContentState
import com.nevoit.cirro.data.model.PageBlockContent
import com.nevoit.cirro.data.model.QueueSource
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.MusicGenre
import com.nevoit.cirro.explore.DiscoveryBannerPager
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.OpenCollectionFromCaller
import com.nevoit.cirro.home.OpenDisplayPage
import com.nevoit.cirro.home.Section
import com.nevoit.cirro.home.StylePicks
import com.nevoit.cirro.home.StyleShelf
import com.nevoit.cirro.ui.LoadFailure
import com.nevoit.cirro.ui.ShelfSection
import com.nevoit.cirro.ui.StatusText
import com.nevoit.cirro.search.SearchBrowseCard
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.navigation.NavigationCaller

@Composable
internal fun ContentBlockView(
    block: ContentBlock,
    onRetry: (ContentBlock) -> Unit,
    onOpenDisplayPage: OpenDisplayPage,
    onOpenCard: OpenCollectionFromCaller,
    onOpenCollection: OpenCollection,
    onPlay: (List<Song>, Int, QueueSource, Boolean) -> Unit,
    onOpenGenre: (MusicGenre, NavigationCaller) -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    if (block.state == ContentState.Loading) return
    val colors = MaterialTheme.colors
    val body: @Composable () -> Unit = {
        if (block.state == ContentState.Failed) {
            LoadFailure({ onRetry(block) }, Modifier.padding(horizontal = 24.dp))
        } else when (val content = block.content) {
            is PageBlockContent.Text -> if (content.text.isNotBlank()) CollectionDescription(
                text = content.text,
                html = null,
                background = rememberColorProducer(colors.pageBackground),
                content = colors.content,
                contentVariant = rememberColorProducer(colors.contentVariant),
                modifier = Modifier.padding(horizontal = 24.dp),
                maxLines = content.maxLines,
            )
            is PageBlockContent.Songs -> if (content.columns.isEmpty()) StatusText("暂无歌曲") else StyleShelf(
                picks = remember(block.title, content) { Section.Ready(StylePicks(block.title, content.columns)) },
                onPlay = { songs, index -> onPlay(songs, index, content.source, content.resolveSongDetails) },
                onRetry = { onRetry(block) },
            )
            is PageBlockContent.Collections -> if (content.items.isEmpty()) StatusText("暂无内容") else CollectionWorksRow(
                title = block.title,
                items = content.items,
                content = colors.content,
                contentVariant = colors.contentVariant,
                onOpen = {},
                onOpenFromCaller = onOpenCard::openWork,
                showSubtitle = content.showSubtitle,
            )
            is PageBlockContent.Genres -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content.items.chunked(2).forEach { row ->
                    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { genre -> key(genre.id) {
                            SearchBrowseCard(genre.name, genre.cover, callerKey = "genre:${genre.id}",
                                onClickFromCaller = { onOpenGenre(genre, it) }, modifier = Modifier.weight(1f))
                        } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            is PageBlockContent.Group -> Column(verticalArrangement = Arrangement.spacedBy(content.spacingDp.dp)) {
                content.blocks.forEach { child -> key(child.key) {
                    ContentBlockView(child, onRetry, onOpenDisplayPage, onOpenCard, onOpenCollection, onPlay, onOpenGenre, visible = visible)
                } }
            }
            is PageBlockContent.Banners -> if (content.items.isNotEmpty()) DiscoveryBannerPager(content.items, visible, onOpenCollection)
        }
    }
    if (block.title.isBlank()) Column(modifier) { body() } else ShelfSection(
        title = block.title,
        modifier = modifier,
        onOpen = block.destination?.let { target -> { onOpenDisplayPage(target.key, target.title) } },
        content = body,
    )
}
