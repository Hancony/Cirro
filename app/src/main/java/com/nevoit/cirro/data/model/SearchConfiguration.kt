package com.nevoit.cirro.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class SearchResultKind { BEST, ARTISTS, ALBUMS, SONGS, PLAYLISTS, MUSIC_VIDEOS }

@Serializable
data class SearchCategoryOption(
    val kind: SearchResultKind,
    val title: String,
    val queryType: String,
    val resultKey: String? = null,
)

@Serializable
data class SearchConfiguration(
    val providerTitle: String,
    val categories: List<SearchCategoryOption>,
    val defaultCategory: SearchResultKind = categories.first().kind,
    val paginationTypes: Map<String, String> = categories.mapNotNull { option ->
        option.resultKey?.let { it to option.queryType }
    }.toMap(),
) {
    init {
        require(categories.isNotEmpty() && categories.map { it.kind }.distinct().size == categories.size) {
            "搜索分类不能为空或重复"
        }
        require(categories.any { it.kind == defaultCategory }) { "默认搜索分类不存在" }
    }

    fun option(kind: SearchResultKind): SearchCategoryOption =
        categories.firstOrNull { it.kind == kind } ?: categories.first { it.kind == defaultCategory }

    companion object {
        // 本地资料库搜索由客户端提供，不需要远端查询标识。
        val Library = SearchConfiguration("资料库", listOf(
            SearchCategoryOption(SearchResultKind.BEST, "最佳结果", ""),
            SearchCategoryOption(SearchResultKind.ARTISTS, "艺人", ""),
            SearchCategoryOption(SearchResultKind.ALBUMS, "专辑", ""),
            SearchCategoryOption(SearchResultKind.SONGS, "歌曲", ""),
            SearchCategoryOption(SearchResultKind.PLAYLISTS, "播放列表", ""),
            SearchCategoryOption(SearchResultKind.MUSIC_VIDEOS, "音乐视频", ""),
        ))
        val Default = Library.copy(providerTitle = "在线音乐")
    }
}
