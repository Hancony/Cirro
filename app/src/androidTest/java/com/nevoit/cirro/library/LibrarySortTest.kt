package com.nevoit.cirro.library

import com.nevoit.cirro.data.sortedByLibraryName
import com.nevoit.cirro.data.LibrarySort
import com.nevoit.cirro.data.LibrarySortField
import com.nevoit.cirro.data.model.LibrarySnapshot
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.sortedForLibrary
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortTest {
    @Test
    fun chineseAndLatinNamesShareTheSameAlphabeticalOrder() {
        val names = listOf("中国", "Taylor Swift", "上海", "Coldplay", "北京", "安静", "Adele")
        assertEquals(
            listOf("Adele", "安静", "北京", "Coldplay", "上海", "Taylor Swift", "中国"),
            names.sortedByLibraryName { it },
        )
    }

    @Test
    fun numbersStayBeforeLettersAndAccentsDoNotCreateSeparateGroups() {
        val names = listOf("周杰伦", "Édith Piaf", "1975", "ADÉLA", "张学友", "Zara")
        assertEquals(
            listOf("1975", "ADÉLA", "Édith Piaf", "Zara", "张学友", "周杰伦"),
            names.sortedByLibraryName { it },
        )
    }

    @Test
    fun latinNamesUseAlphabeticalOrderIgnoringCaseAndOuterSpaces() {
        val names = listOf("Zebra", " banana ", "apple", "Cherry")
        assertEquals(listOf("apple", " banana ", "Cherry", "Zebra"), names.sortedByLibraryName { it })
    }

    @Test
    fun chineseNamesUsePinyinOrder() {
        val names = listOf("中国", "北京", "上海", "安静")
        assertEquals(listOf("安静", "北京", "上海", "中国"), names.sortedByLibraryName { it })
    }

    @Test
    fun equalNamesKeepTheirRelativeOrder() {
        val items = listOf(1 to "Beta", 2 to "Alpha", 3 to "alpha")
        assertEquals(listOf(2, 3, 1), items.sortedByLibraryName { it.second }.map { it.first })
    }

    @Test
    fun descendingPinyinOrderKeepsEqualNamesInTheirOriginalOrder() {
        val items = listOf(1 to "北京", 2 to "Alpha", 3 to "alpha", 4 to "中国")
        assertEquals(listOf(4, 1, 2, 3), items.sortedByLibraryName(descending = true) { it.second }.map { it.first })
    }

    @Test
    fun songsCanBeGroupedByArtistOrAlbumUsingPinyin() {
        val songs = listOf(
            Song(1, "A", artists = listOf("中国"), album = "北京"),
            Song(2, "B", artists = listOf("北京"), album = "中国"),
        )
        val snapshot = LibrarySnapshot(42)
        assertEquals(listOf(2L, 1L), songs.sortedForLibrary(LibrarySort(LibrarySortField.Artist), snapshot).map { it.id })
        assertEquals(listOf(1L, 2L), songs.sortedForLibrary(LibrarySort(LibrarySortField.Album), snapshot).map { it.id })
    }
}
