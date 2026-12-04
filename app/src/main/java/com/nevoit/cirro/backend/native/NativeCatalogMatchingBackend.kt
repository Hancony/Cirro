package com.nevoit.cirro.backend.native

import com.nevoit.cirro.backend.CatalogMatchingBackend
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.lyrics.data.AppleAlbum
import com.nevoit.cirro.lyrics.data.AppleSearchResult
import com.nevoit.cirro.lyrics.data.AppleSongCandidate
import com.nevoit.cirro.lyrics.data.QqSongCandidate

internal object NativeCatalogMatchingBackend : CatalogMatchingBackend {
    override fun albumCandidates(info: CollectionInfo, albums: List<AppleAlbum>) =
        AppleAlbumMatcher.candidates(info, albums)

    override fun matchAlbum(info: CollectionInfo, songs: List<Song>, albums: List<AppleAlbum>) =
        AppleAlbumMatcher.match(info, songs, albums)

    override fun artistRepresentatives(artistId: Long, songs: List<Song>) =
        AppleArtistMatcher.representatives(artistId, songs)

    override fun matchArtist(artistId: Long, name: String, results: List<Pair<Song, AppleSearchResult>>) =
        AppleArtistMatcher.match(artistId, name, results)

    override fun rankAppleSongs(candidates: List<AppleSongCandidate>, song: Song) =
        AppleSongMatcher.ranked(candidates, song)

    override fun matchQqSong(candidates: List<QqSongCandidate>, song: Song) =
        QqSongMatcher.best(candidates, song)
}
