package com.nevoit.cirro.backend.native

import com.nevoit.cirro.lyrics.data.LyricsBridge

import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.lyrics.data.AppleAlbum
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

internal object AppleAlbumMatcher {
    fun candidates(info: CollectionInfo, albums: List<AppleAlbum>): List<AppleAlbum> =
        Json.decodeFromJsonElement(LyricsBridge.match("albumCandidates", Json.encodeToString(Request(info, emptyList(), albums))))

    fun match(info: CollectionInfo, songs: List<Song>, albums: List<AppleAlbum>): AppleAlbum? =
        Json.decodeFromJsonElement(LyricsBridge.match("albumMatch", Json.encodeToString(Request(info, songs, albums))))

    @Serializable
    private data class Request(val info: CollectionInfo, val songs: List<Song>, val albums: List<AppleAlbum>)
}
