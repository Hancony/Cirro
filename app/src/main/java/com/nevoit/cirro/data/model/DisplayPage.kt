package com.nevoit.cirro.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 列表 key 是后端提供的稳定身份；切换或刷新不能用名称、下标识别列表。 */
@Serializable
data class DisplayPage(
    val title: String,
    val lists: List<DisplayList>,
    val showSegmentedControl: Boolean = false,
    val initialListKey: String = lists.firstOrNull()?.key.orEmpty(),
) {
    init {
        require(lists.isNotEmpty()) { "展示页至少需要一个列表，空态请传空列表内容" }
        require(lists.all { it.key.isNotBlank() } && lists.map { it.key }.distinct().size == lists.size) {
            "展示页列表 key 必须非空且唯一"
        }
        require(lists.any { it.key == initialListKey }) { "默认列表不存在" }
    }

    fun selectedList(selectedKey: String?): DisplayList =
        lists.firstOrNull { showSegmentedControl && it.key == selectedKey }
            ?: lists.first { it.key == initialListKey }
}

@Serializable
sealed interface DisplayList {
    val key: String
    val title: String
    val nextCursor: String?

    @Serializable
    @SerialName("songs")
    data class Songs(
        override val key: String,
        override val title: String,
        val songs: List<Song> = emptyList(),
        val source: QueueSource = QueueSource(title = title),
        val showPlayAll: Boolean = true,
        val showShuffle: Boolean = true,
        override val nextCursor: String? = null,
    ) : DisplayList

    @Serializable
    @SerialName("collections")
    data class Collections(
        override val key: String,
        override val title: String,
        val collections: List<CollectionInfo> = emptyList(),
        val showSubtitle: Boolean = true,
        override val nextCursor: String? = null,
    ) : DisplayList
}

fun DisplayList.appendPage(next: DisplayList, requestedCursor: String): DisplayList {
    require(key == next.key) { "分页返回了其他列表" }
    require(next.nextCursor == null || next.nextCursor != requestedCursor) { "分页游标没有推进" }
    return when {
        this is DisplayList.Songs && next is DisplayList.Songs -> copy(
            songs = (songs + next.songs).distinctBy { it.id }, nextCursor = next.nextCursor,
        )
        this is DisplayList.Collections && next is DisplayList.Collections -> copy(
            collections = (collections + next.collections).distinctBy { it.kind to it.id }, nextCursor = next.nextCursor,
        )
        else -> error("分页列表类型发生变化")
    }
}

internal object DisplayPageKeys {
    const val FreshSongs = "discovery.fresh-songs"
    const val NewAlbums = "discovery.new-albums"
}
