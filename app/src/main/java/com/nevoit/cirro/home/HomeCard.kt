package com.nevoit.cirro.home

import com.nevoit.cirro.data.RadioOpening
import com.nevoit.cirro.data.model.CollectionKind

data class HomeCard(
    val key: String,
    val image: HomeCardImage,
    val title: HomeCardTitle,
    val action: HomeCardAction,
    val failed: Boolean = false,
) {
    val covers: List<String> get() = image.covers
}

sealed interface HomeCardImage {
    val covers: List<String>

    // 单图的列表是加载失败时依次尝试的候选，不是同时展示的图片。
    data class Crop(override val covers: List<String>) : HomeCardImage, MemoryCardImage

    data class SquareBlur(override val covers: List<String>) : HomeCardImage, MemoryCardImage

    // 三个位置独立，即使 URL 相同也要分别完成加载，才能放行整张图片层的入场动画。
    data class ThreeCircles(
        val main: String,
        val second: String,
        val third: String,
    ) : HomeCardImage {
        override val covers: List<String> get() = listOf(main, second, third).filter { it.isNotEmpty() }
    }
}

sealed interface HomeCardTitle {
    data class Artists(val subtitle: String, val artists: List<String>) : HomeCardTitle

    data class Headline(
        val title: String,
        val overline: String? = null,
        val subtitle: String? = null,
    ) : HomeCardTitle
}

sealed interface HomePageDestination

sealed interface HomeCardAction {
    data class Collection(val kind: CollectionKind, val id: Long, val title: String) : HomeCardAction, HomePageDestination

    data class DisplayPage(val key: String, val title: String) : HomeCardAction, HomePageDestination

    data class Radio(val opening: RadioOpening) : HomeCardAction
}

internal fun entryCard(
    title: String,
    kind: CollectionKind,
    id: Long,
    detail: Section<EntryDetail>,
): HomeCard = HomeCard(
    key = "entry:$kind:$id",
    image = HomeCardImage.SquareBlur(detail.dataOrNull?.covers.orEmpty()),
    title = HomeCardTitle.Artists(title, detail.dataOrNull?.artists.orEmpty()),
    action = HomeCardAction.Collection(kind, id, title),
    failed = detail is Section.Failed,
)

internal fun RadioOpening.toHomeCard(): HomeCard {
    val artist = seed.artists.firstOrNull().orEmpty()
    return HomeCard(
        key = "radio",
        image = HomeCardImage.ThreeCircles(
            main = seed.cover,
            second = guestCovers.getOrNull(0).orEmpty(),
            third = guestCovers.getOrNull(1).orEmpty(),
        ),
        title = HomeCardTitle.Headline(
            title = if (artist.isEmpty()) "为你电台" else "$artist 与类似艺人",
            overline = "最近七天最常听",
        ),
        action = HomeCardAction.Radio(this),
    )
}

