package com.nevoit.cirro.backend.native

import com.nevoit.cirro.lyrics.data.LyricsBridge

import com.nevoit.cirro.data.model.AppleArtistMatch
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.lyrics.data.AppleSearchResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

internal object AppleArtistMatcher {
    fun representatives(artistId: Long, songs: List<Song>): List<Song> = Json.decodeFromJsonElement(
        LyricsBridge.match("artistRepresentatives", Json.encodeToString(Representatives(artistId, songs))),
    )

    fun match(artistId: Long, artistName: String, results: List<Pair<Song, AppleSearchResult>>): AppleArtistMatch? =
        Json.decodeFromJsonElement(LyricsBridge.match("artistMatch", Json.encodeToString(Request(artistId, artistName, results))))

    @Serializable
    private data class Representatives(val artistId: Long, val songs: List<Song>)

    @Serializable
    private data class Request(val artistId: Long, val artistName: String, val results: List<Pair<Song, AppleSearchResult>>)
}
