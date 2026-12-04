package com.nevoit.cirro.detail

import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.DisplayList
import com.nevoit.cirro.data.model.DisplayPage
import com.nevoit.cirro.data.model.QueueSource
import com.nevoit.cirro.data.model.Song
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayPageTest {
    private val recommended = DisplayList.Songs(
        key = "recommended",
        title = "Recommendations",
        songs = listOf(Song(1)),
        showPlayAll = false,
        showShuffle = true,
    )
    private val followed = DisplayList.Songs(
        key = "followed",
        title = "Following",
        songs = listOf(Song(2), Song(3)),
        source = QueueSource(title = "Followed artists"),
        showPlayAll = true,
        showShuffle = false,
    )

    @Test
    fun selectingASegmentUsesItsOwnListPlaybackSourceAndButtonConfiguration() {
        val page = DisplayPage("Songs", listOf(recommended, followed), showSegmentedControl = true)
        val selected = page.selectedList("followed") as DisplayList.Songs
        assertSame(followed, selected)
        assertEquals(listOf(2L, 3L), selected.songs.map { it.id })
        assertEquals("Followed artists", selected.source.title)
        assertTrue(selected.showPlayAll)
        assertFalse(selected.showShuffle)
        assertFalse(recommended.showPlayAll)
        assertTrue(recommended.showShuffle)
    }

    @Test
    fun selectionSurvivesReorderingAndFallsBackWhenTheSelectedListIsRemoved() {
        val page = DisplayPage("Songs", listOf(recommended, followed), showSegmentedControl = true)
        assertSame(followed, page.copy(lists = listOf(followed, recommended)).selectedList("followed"))
        assertSame(recommended, page.copy(lists = listOf(recommended)).selectedList("followed"))
    }

    @Test
    fun hidingTheSelectorUsesTheBackendDefaultInsteadOfAHiddenPreviousSelection() {
        val page = DisplayPage("Songs", listOf(recommended, followed), initialListKey = "followed")
        assertSame(followed, page.selectedList(null))
        assertSame(followed, page.selectedList("recommended"))
    }

    @Test
    fun serializableConfigurationSupportsBothSongsAndCoverListsWithoutUiCallbacks() {
        val covers = DisplayList.Collections(
            "albums", "Albums", listOf(CollectionInfo(CollectionKind.ALBUM, 4_000_000_001)), showSubtitle = false,
        )
        val page = DisplayPage("Mixed sources", listOf(recommended, followed, covers), showSegmentedControl = true)
        val encoded = Json.encodeToString(page)
        val decoded = Json.decodeFromString<DisplayPage>(encoded)
        assertEquals(page, decoded)
        assertEquals(covers, decoded.selectedList("albums"))
    }

    @Test
    fun duplicateOrMissingListKeysAreRejectedButEmptyListContentIsValid() {
        assertTrue(runCatching { DisplayPage("Invalid", emptyList()) }.isFailure)
        assertTrue(runCatching { DisplayPage("Invalid", listOf(recommended, recommended)) }.isFailure)
        assertTrue(runCatching { DisplayPage("Invalid", listOf(recommended), initialListKey = "missing") }.isFailure)
        val empty = recommended.copy(songs = emptyList())
        assertEquals(empty, DisplayPage("Empty", listOf(empty)).selectedList(null))
    }
}
