package com.nevoit.cirro.data

import com.nevoit.cirro.backend.native.QqSongMatcher

import com.nevoit.cirro.backend.native.AppleSongMatcher

import com.nevoit.cirro.backend.native.AppleArtistMatcher

import com.nevoit.cirro.backend.native.AppleAlbumMatcher


import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.lyrics.data.AppleAlbum
import com.nevoit.cirro.lyrics.data.AppleAlbumTrack
import com.nevoit.cirro.lyrics.data.AppleArtistCandidate
import com.nevoit.cirro.lyrics.data.AppleSearchResult
import com.nevoit.cirro.lyrics.data.AppleSongCandidate
import com.nevoit.cirro.lyrics.data.QqSongCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeCatalogMatchingTest {
    @Test
    fun packagedAppleMatcherPreservesUnicodeRankingAndRecordingFilters() {
        val song = Song(1, "Lemon", listOf("米津玄師"), durationMs = 255_000)
        val candidate = AppleSongCandidate("1", "Lemon (主题曲)", "米津玄师", durationMs = 255_000)
        assertEquals(listOf(candidate), AppleSongMatcher.ranked(listOf(candidate.copy(id = "live", name = "Lemon (Live)"), candidate), song,
        ))
    }

    @Test
    fun packagedQqMatcherReturnsTheOriginalCandidateAndRejectsAnotherRecording() {
        val song = Song(1, "晴天", listOf("周杰伦"), "叶惠美", durationMs = 269_500)
        val candidate = QqSongCandidate("97773", song.name, song.artists, song.album, 269_000)
        assertEquals(candidate, QqSongMatcher.best(listOf(candidate), song))
        assertNull(QqSongMatcher.best(listOf(candidate.copy(name = "晴天 (Live)")), song))
    }

    @Test
    fun packagedArtistMatcherReadsPairSerializationAndRequiresIndependentEvidence() {
        val songs = listOf(
            Song(1, "First", listOf("Artist"), "A", durationMs = 180_000, artistIds = listOf(42)),
            Song(2, "Second", listOf("Artist"), "B", durationMs = 190_000, artistIds = listOf(42)),
        )
        val results = songs.map { song -> song to AppleSearchResult(
            listOf(AppleSongCandidate(song.id.toString(), song.name, "Artist", song.album, song.durationMs,
                artists = listOf(AppleArtistCandidate("100", "Artist")))), "cn", false,
        ) }
        assertEquals(songs, AppleArtistMatcher.representatives(42, songs))
        assertEquals("100", AppleArtistMatcher.match(42, "Artist", results)?.appleArtistId)
        assertNull(AppleArtistMatcher.match(42, "Artist", results.take(1)))
    }

    @Test
    fun packagedAlbumMatcherHandlesDefaultFieldsAndPrefersEquivalentMotionArtwork() {
        val info = CollectionInfo(CollectionKind.ALBUM, 1, title = "Album", author = "Artist", trackCount = 1)
        val songs = listOf(Song(1, "Track", durationMs = 180_000))
        val album = AppleAlbum("1", "Album", "Artist", 1, tracks = listOf(AppleAlbumTrack("Track", 180_000)))
        val motion = album.copy(id = "2", videoUrl = "https://example.test/motion.m3u8")
        assertEquals(listOf(album, motion), AppleAlbumMatcher.candidates(info, listOf(album, motion)))
        assertEquals(motion, AppleAlbumMatcher.match(info, songs, listOf(album, motion)))
        assertNull(AppleAlbumMatcher.match(info, emptyList(), listOf(album)))
    }
}
