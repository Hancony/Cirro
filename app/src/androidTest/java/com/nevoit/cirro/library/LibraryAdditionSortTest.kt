package com.nevoit.cirro.library

import com.nevoit.cirro.data.LibrarySort
import com.nevoit.cirro.data.LibrarySortField
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.LibraryCollection
import com.nevoit.cirro.data.model.LibrarySnapshot
import com.nevoit.cirro.data.model.LibraryTrack
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.cachedSongs
import com.nevoit.cirro.data.sortedForLibrary
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryAdditionSortTest {
    @Test
    fun playlistsAndAlbumsRespectBothAdditionDirectionsIncludingInitialDates() {
        for (kind in listOf(CollectionKind.PLAYLIST, CollectionKind.ALBUM)) {
            val collections = listOf(
                LibraryCollection(CollectionInfo(kind, 1), addedAtMs = -1),
                LibraryCollection(CollectionInfo(kind, 2), addedAtMs = 100),
                LibraryCollection(CollectionInfo(kind, 3), addedAtMs = 0),
            )
            assertEquals(listOf(2L, 3L, 1L), collections.sortedForLibrary(
                LibrarySort(LibrarySortField.AddedTime, descending = true),
            ).map { it.info.id })
            assertEquals(listOf(1L, 3L, 2L), collections.sortedForLibrary(
                LibrarySort(LibrarySortField.AddedTime),
            ).map { it.info.id })
        }
    }

    @Test
    fun songUsesItsLatestAdditionAcrossLikesAndMultipleAlbums() {
        val one = Song(1, "One")
        val two = Song(2, "Two")
        val three = Song(3, "Three")
        val snapshot = LibrarySnapshot(
            userId = 42,
            likedSongs = listOf(one, two),
            likedTracks = listOf(LibraryTrack(1, 10), LibraryTrack(2, 30)),
            albums = listOf(
                LibraryCollection(CollectionInfo(CollectionKind.ALBUM, 100), addedAtMs = 20),
                LibraryCollection(CollectionInfo(CollectionKind.ALBUM, 200), addedAtMs = 40),
            ),
            albumSongs = mapOf(100L to listOf(one, three), 200L to listOf(one)),
        )
        val songs = snapshot.cachedSongs()
        assertEquals(listOf(1L, 2L, 3L), songs.sortedForLibrary(
            LibrarySort(LibrarySortField.AddedTime, descending = true), snapshot,
        ).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), songs.sortedForLibrary(
            LibrarySort(LibrarySortField.AddedTime), snapshot,
        ).map { it.id })
    }

    @Test
    fun unknownDatesStayLastAndInitialSyntheticDatesRetainTheirOrder() {
        val songs = listOf(Song(1), Song(2), Song(3), Song(4))
        val snapshot = LibrarySnapshot(
            userId = 42,
            likedTracks = listOf(LibraryTrack(1, 0), LibraryTrack(2, -1), LibraryTrack(3, -2)),
        )
        assertEquals(listOf(1L, 2L, 3L, 4L), songs.sortedForLibrary(
            LibrarySort(LibrarySortField.AddedTime, descending = true), snapshot,
        ).map { it.id })
        assertEquals(listOf(3L, 2L, 1L, 4L), songs.sortedForLibrary(
            LibrarySort(LibrarySortField.AddedTime), snapshot,
        ).map { it.id })
    }
}
