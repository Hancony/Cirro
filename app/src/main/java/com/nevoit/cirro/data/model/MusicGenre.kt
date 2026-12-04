package com.nevoit.cirro.data.model

import kotlinx.serialization.Serializable

@Serializable
data class MusicGenre(
    val id: Long,
    val name: String,
    val englishName: String = "",
    val level: Int = 1,
    val parentId: Long? = null,
    val children: List<MusicGenre> = emptyList(),
    val cover: String = "",
    val colorDeep: String = "",
    val colorShallow: String = "",
    val link: String = "",
    val showText: String = "",
    val tabs: List<String> = emptyList(),
)

@Serializable
data class MusicGenreDetail(
    val id: Long,
    val name: String,
    val englishName: String = "",
    val level: Int = 1,
    val parentNames: String = "",
    val description: String = "",
    val covers: List<String> = emptyList(),
    val colorDeep: String = "",
    val colorShallow: String = "",
    val songCount: String = "",
    val artistCount: String = "",
    val tabs: List<String> = emptyList(),
)

enum class MusicGenreContent(val wireType: String) {
    SONGS("song"), ALBUMS("album"), ARTISTS("artist"), PLAYLISTS("playlist"),
}

@Serializable
data class MusicGenrePage(
    val songs: List<Song> = emptyList(),
    val collections: List<CollectionInfo> = emptyList(),
    val nextCursor: Long? = null,
    val total: Long? = null,
)
