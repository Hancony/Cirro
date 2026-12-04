package com.nevoit.cirro.backend

import com.nevoit.cirro.data.model.AppleArtistMatch
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.lyrics.data.AppleAlbum
import com.nevoit.cirro.lyrics.data.AppleSearchResult
import com.nevoit.cirro.lyrics.data.AppleSongCandidate
import com.nevoit.cirro.lyrics.data.QqSongCandidate

internal interface CatalogMatchingBackend {
    fun albumCandidates(info: CollectionInfo, albums: List<AppleAlbum>): List<AppleAlbum>
    fun matchAlbum(info: CollectionInfo, songs: List<Song>, albums: List<AppleAlbum>): AppleAlbum?
    fun artistRepresentatives(artistId: Long, songs: List<Song>): List<Song>
    fun matchArtist(artistId: Long, name: String, results: List<Pair<Song, AppleSearchResult>>): AppleArtistMatch?
    fun rankAppleSongs(candidates: List<AppleSongCandidate>, song: Song): List<AppleSongCandidate>
    fun matchQqSong(candidates: List<QqSongCandidate>, song: Song): QqSongCandidate?
}
