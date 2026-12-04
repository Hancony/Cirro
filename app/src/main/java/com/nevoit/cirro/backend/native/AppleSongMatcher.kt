package com.nevoit.cirro.backend.native

import com.nevoit.cirro.lyrics.data.LyricsBridge

import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.lyrics.data.AppleSongCandidate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

internal object AppleSongMatcher {
    fun best(candidates: List<AppleSongCandidate>, song: Song): AppleSongCandidate? =
        ranked(candidates, song).firstOrNull()

    fun ranked(candidates: List<AppleSongCandidate>, song: Song): List<AppleSongCandidate> =
        Json.decodeFromJsonElement(LyricsBridge.match("appleSongs", Json.encodeToString(Request(song, candidates))))

    @Serializable
    private data class Request(val song: Song, val candidates: List<AppleSongCandidate>)
}
