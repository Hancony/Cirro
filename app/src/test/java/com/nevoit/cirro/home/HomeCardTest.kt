package com.nevoit.cirro.home

import com.nevoit.cirro.data.RadioOpening
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.MemoryPeriod
import com.nevoit.cirro.data.model.MemoryPlaylist
import com.nevoit.cirro.data.model.MemoryPlaylists
import com.nevoit.cirro.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCardTest {
    @Test
    fun entriesKeepTheirIdentityAndDestinationAcrossLoadingAndFailure() {
        val loading = HomeUiState().cards
        val failed = HomeUiState(daily = Section.Failed("offline")).cards
        val ready = HomeUiState(
            daily = Section.Ready(EntryDetail(listOf("first", "fallback"), listOf("A", "B"))),
        ).cards

        assertEquals(loading.map { it.key }, failed.map { it.key })
        assertEquals(loading.map { it.key }, ready.map { it.key })
        assertEquals(HomeCardTitle.Artists("每日推荐", emptyList()), loading.first().title)
        assertEquals(HomeCardTitle.Artists("每日推荐", listOf("A", "B")), ready.first().title)
        assertEquals(HomeCardImage.SquareBlur(listOf("first", "fallback")), ready.first().image)
        assertEquals(HomeCardAction.Collection(CollectionKind.DAILY, 0, "每日推荐"), ready.first().action)
        assertFalse(loading.first().failed)
        assertTrue(failed.first().failed)
        assertFalse(ready.first().failed)
    }

    @Test
    fun radioAddsAPreparedCardWithoutChangingEntryOrderOrKeys() {
        val opening = RadioOpening(
            seed = Song(1, artists = listOf("Artist"), cover = "album"),
            songs = listOf(Song(2)),
            guestCovers = listOf("portrait1", "portrait2"),
        )
        val entries = HomeUiState().cards
        val cards = HomeUiState(radio = Section.Ready(opening)).cards

        assertEquals(entries, cards.take(entries.size))
        assertEquals(cards.size, cards.map { it.key }.distinct().size)
        val radio = cards.last()
        assertEquals(HomeCardImage.ThreeCircles("album", "portrait1", "portrait2"), radio.image)
        assertEquals(listOf("album", "portrait1", "portrait2"), radio.covers)
        assertEquals(HomeCardTitle.Headline("Artist 与类似艺人", overline = "最近七天最常听"), radio.title)
        assertSame(opening, (radio.action as HomeCardAction.Radio).opening)
    }

    @Test
    fun unavailableRadioDoesNotLeaveAnUnplayablePlaceholder() {
        assertEquals(HomeUiState().cards, HomeUiState(radio = Section.Failed("offline")).cards)
    }

    @Test
    fun partialRadioArtworkPreservesSlotsAndStillHasAPlayableAction() {
        val opening = RadioOpening(Song(1, cover = "album"), listOf(Song(2)), listOf("portrait"))
        val card = opening.toHomeCard()

        assertEquals(HomeCardImage.ThreeCircles("album", "portrait", ""), card.image)
        assertEquals(listOf("album", "portrait"), card.covers)
        assertEquals(HomeCardTitle.Headline("为你电台", overline = "最近七天最常听"), card.title)
        assertSame(opening, (card.action as HomeCardAction.Radio).opening)
    }

    @Test
    fun shelvesKeepTheirLayoutPolicyAcrossLoadingFailureAndNewContent() {
        val content = Section.Ready(listOf(
            ShelfCard(1, "With subtitle", subtitle = "Artist", showLogo = true),
            ShelfCard(2, "Without subtitle", showLogo = false),
        ))
        val failure = Section.Failed("offline")
        for (state in listOf(HomeUiState(), HomeUiState(recent = failure, shelf = failure), HomeUiState(recent = content, shelf = content))) {
            assertTrue(state.recentSection.showSubtitle)
            assertTrue(state.recentSection.revealNewItems)
            assertFalse(state.radarSection.showSubtitle)
            assertNull(state.recentSection.header.destination)
            assertNull(state.radarSection.header.destination)
        }
        val ready = HomeUiState(recent = content, shelf = content)
        assertSame(content, ready.recentSection.content)
        assertSame(content, ready.radarSection.content)
        assertEquals(listOf(true, false), ready.radarSection.content.dataOrNull!!.map { it.showLogo })
        assertEquals(listOf("Artist", null), ready.recentSection.content.dataOrNull!!.map { it.subtitle })
    }

    @Test
    fun sectionTitlesNavigateOnlyWhenTheCallerProvidesADestination() {
        val destination = HomeCardAction.Collection(CollectionKind.PLAYLIST, 4_000_000_001, "All playlists")
        val opened = mutableListOf<HomeCardAction.Collection>()
        val onOpen: OpenCollection = { kind, id, title, _, _, _ ->
            opened += HomeCardAction.Collection(kind, id, title)
        }
        assertNull(HomeSectionHeader("Static heading").onOpen(onOpen))
        HomeSectionHeader("Clickable heading", destination).onOpen(onOpen)!!.invoke()
        assertEquals(listOf(destination), opened)
    }

    @Test
    fun sectionTitlesCanOpenABackendDefinedDisplayPageWithoutACollectionId() {
        val target = HomeCardAction.DisplayPage("custom:all-songs", "All songs")
        val opened = mutableListOf<Pair<String, String>>()
        HomeSectionHeader("Browse", target).onOpen(
            onOpen = { _, _, _, _, _, _ -> error("Should open a display page") },
            onOpenDisplayPage = { key, title -> opened += key to title },
        )!!.invoke()
        assertEquals(listOf("custom:all-songs" to "All songs"), opened)
    }

    @Test
    fun songSectionKeepsTheProvidedColumnBoundariesAndQueueOrder() {
        val first = listOf(Song(1), Song(2))
        val second = listOf(Song(3), Song(4), Song(5))
        val picks = Section.Ready(StylePicks("For you", listOf(first, second)))
        val section = HomeUiState(style = picks).songSection

        assertEquals("For you", section.header.title)
        assertNull(section.header.destination)
        assertSame(picks, section.content)
        assertEquals(listOf(first, second), section.content.dataOrNull!!.columns)
        assertEquals(first + second, section.content.dataOrNull!!.songs)
    }

    @Test
    fun memoryCardsUseTheProvidedYearOrMonthAndKeepTheOriginalImageSource() {
        val monthly = MemoryPlaylist(10, "Custom monthly title", "month-cover", "", "A、B", MemoryPeriod(2024, 9))
        val annual = MemoryPlaylist(11, "Custom annual title", "year-cover", "", "C", MemoryPeriod(2023))
        val state = HomeUiState(memories = Section.Ready(MemoryPlaylists(playlists = listOf(monthly, annual))))
        val cards = state.memorySection.content.dataOrNull!!

        assertTrue(state.showMemories)
        assertEquals(listOf(MemoryPeriod(2024, 9), MemoryPeriod(2023)), cards.map { it.period })
        assertEquals(listOf("9", "'23"), cards.map { it.period.number })
        assertEquals(listOf(listOf("A", "B"), listOf("C")), cards.map { it.artists })
        assertEquals(MemoryCardImage.FluidGradient(listOf("month-cover")), cards.first().image)
        assertEquals(HomeCardAction.Collection(CollectionKind.PLAYLIST, 11, annual.title), cards.last().action)
        assertEquals(cards.size, cards.map { it.key }.distinct().size)
    }

    @Test
    fun undatedMemoryCacheDoesNotInventAPeriodAndFailuresStillAllowRetry() {
        val undated = MemoryPlaylist(10, "Unknown period", "cover", "", "Artist")
        val cached = HomeUiState(memories = Section.Ready(MemoryPlaylists(playlists = listOf(undated))))
        assertNull(undated.toHomeCard())
        assertFalse(cached.showMemories)
        assertEquals(emptyList<MemoryHomeCard>(), cached.memorySection.content.dataOrNull)

        val failure = Section.Failed("offline")
        val failed = HomeUiState(memories = failure)
        assertTrue(failed.showMemories)
        assertSame(failure, failed.memorySection.content)
    }
}
