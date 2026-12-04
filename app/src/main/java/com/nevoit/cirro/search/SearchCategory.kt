package com.nevoit.cirro.search

import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.SearchCandidates

internal typealias SearchCategory = com.nevoit.cirro.data.model.SearchResultKind

internal fun SearchCategory.filter(candidates: SearchCandidates): SearchCandidates {
    val (resultKey, collectionKind) = when (this) {
        SearchCategory.BEST -> return candidates
        SearchCategory.ARTISTS -> "artists" to CollectionKind.ARTIST
        SearchCategory.ALBUMS -> "albums" to CollectionKind.ALBUM
        SearchCategory.PLAYLISTS -> "playlists" to CollectionKind.PLAYLIST
        SearchCategory.SONGS -> "songs" to null
        SearchCategory.MUSIC_VIDEOS -> "mvs" to null
    }
    return candidates.copy(
        keywords = emptyList(),
        songs = if (this == SearchCategory.SONGS) candidates.songs else emptyList(),
        collections = candidates.collections.filter { it.kind == collectionKind },
        videos = if (this == SearchCategory.MUSIC_VIDEOS) candidates.videos else emptyList(),
        order = listOf(resultKey),
    )
}
