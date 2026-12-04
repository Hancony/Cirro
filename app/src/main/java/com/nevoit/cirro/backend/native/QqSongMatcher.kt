package com.nevoit.cirro.backend.native

import com.nevoit.cirro.lyrics.data.LyricsBridge

import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.lyrics.data.QqSongCandidate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

internal object QqSongMatcher {
    fun best(candidates: List<QqSongCandidate>, song: Song): QqSongCandidate? =
        Json.decodeFromJsonElement(LyricsBridge.match("qqSong", Json.encodeToString(Request(song, candidates))))

    @Serializable
    private data class Request(val song: Song, val candidates: List<QqSongCandidate>)
}
