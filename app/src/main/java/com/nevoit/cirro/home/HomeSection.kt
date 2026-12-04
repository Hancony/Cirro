package com.nevoit.cirro.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.MemoryPeriod
import com.nevoit.cirro.data.model.MemoryPlaylist
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.ui.ShelfSection

data class HomeSectionHeader(
    val title: String,
    val destination: HomePageDestination? = null,
)

data class CoverShelf(
    val header: HomeSectionHeader,
    val content: Section<List<ShelfCard>>,
    val kind: CollectionKind,
    val showSubtitle: Boolean,
    val revealNewItems: Boolean = false,
)

data class SongShelf(
    val header: HomeSectionHeader,
    val content: Section<StylePicks>,
)

data class MemoryShelf(
    val header: HomeSectionHeader,
    val content: Section<List<MemoryHomeCard>>,
)

sealed interface MemoryCardImage {
    val covers: List<String>

    data class FluidGradient(override val covers: List<String>) : MemoryCardImage
}

data class MemoryHomeCard(
    val key: String,
    val image: MemoryCardImage,
    // month 为 null 是年回忆，其余为指定年月的月回忆；时间必须由调用方提供。
    val period: MemoryPeriod,
    val artists: List<String>,
    val action: HomeCardAction.Collection,
)

internal fun MemoryPlaylist.toHomeCard(): MemoryHomeCard? {
    // 旧缓存可能缺少时间，不能用当前日期替它编造一张月/年回忆。
    val period = period ?: return null
    return MemoryHomeCard(
        key = "memory:$id",
        image = MemoryCardImage.FluidGradient(listOf(cover)),
        period = period,
        artists = subtitle.split('、').filter { it.isNotBlank() },
        action = HomeCardAction.Collection(CollectionKind.PLAYLIST, id, title),
    )
}

@Composable
internal fun HomeCoverSection(
    section: CoverShelf,
    onRetry: () -> Unit,
    onOpen: OpenCollectionFromCaller,
    onOpenTitle: OpenCollection,
    modifier: Modifier = Modifier,
    onOpenDisplayPage: OpenDisplayPage = { _, _ -> },
) {
    ShelfSection(section.header.title, modifier, onOpen = section.header.onOpen(onOpenTitle, onOpenDisplayPage)) {
        PlaylistShelf(section, onRetry, onOpen)
    }
}

@Composable
internal fun HomeSongSection(
    section: SongShelf,
    onPlay: (List<Song>, Int) -> Unit,
    onRetry: () -> Unit,
    onOpenTitle: OpenCollection,
    modifier: Modifier = Modifier,
    onOpenDisplayPage: OpenDisplayPage = { _, _ -> },
) {
    ShelfSection(section.header.title, modifier, onOpen = section.header.onOpen(onOpenTitle, onOpenDisplayPage)) {
        StyleShelf(section.content, onPlay, onRetry)
    }
}

@Composable
internal fun HomeMemorySection(
    section: MemoryShelf,
    onRetry: () -> Unit,
    onOpen: OpenCollectionFromCaller,
    onOpenFluid: OpenCollectionFromCaller,
    onOpenTitle: OpenCollection,
    modifier: Modifier = Modifier,
    onOpenDisplayPage: OpenDisplayPage = { _, _ -> },
) {
    ShelfSection(section.header.title, modifier, onOpen = section.header.onOpen(onOpenTitle, onOpenDisplayPage)) {
        MemoryPlaylistShelf(section.content, onRetry, onOpen, onOpenFluid)
    }
}

internal fun HomeSectionHeader.onOpen(
    onOpen: OpenCollection,
    onOpenDisplayPage: OpenDisplayPage = { _, _ -> },
): (() -> Unit)? = when (val target = destination) {
    is HomeCardAction.Collection -> { { onOpen(target.kind, target.id, target.title, "", "") } }
    is HomeCardAction.DisplayPage -> { { onOpenDisplayPage(target.key, target.title) } }
    null -> null
}
