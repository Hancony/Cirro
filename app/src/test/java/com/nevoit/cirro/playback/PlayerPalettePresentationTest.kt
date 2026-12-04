package com.nevoit.cirro.playback

import com.materialkolor.palettes.TonalPalette
import com.nevoit.cirro.palette.CoverSeed
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPalettePresentationTest {
    private fun seed(color: Int) = CoverSeed(color, false, TonalPalette.fromInt(color))

    @Test
    fun nextCoverRetainsThePreviousPaletteUntilItsOwnPaletteArrives() {
        val state = PlayerPalettePresentation()
        val previous = seed(0xFF335588.toInt())
        val next = seed(0xFFBB6644.toInt())
        state.request("previous", previous)
        val request = state.request("next", null)
        assertSame(previous, state.seed)
        assertNull(state.resolvedCover)
        state.resolve(request, next)
        assertSame(next, state.seed)
    }

    @Test
    fun paletteFailureDoesNotClearAVisiblePaletteWithoutAConfirmedMissingImage() {
        val state = PlayerPalettePresentation()
        val previous = seed(0xFF335588.toInt())
        state.request("previous", previous)
        val request = state.request("next", null)
        state.resolve(request, null)
        assertSame(previous, state.seed)
        state.confirmMissingImage("next")
        assertNull(state.seed)
    }

    @Test
    fun missingImageWaitsForThePaletteRequestBeforeFallingBack() {
        val state = PlayerPalettePresentation()
        val previous = seed(0xFF335588.toInt())
        state.request("previous", previous)
        val request = state.request("next", null)
        state.confirmMissingImage("next")
        assertSame(previous, state.seed)
        state.resolve(request, null)
        assertNull(state.seed)
    }

    @Test
    fun anEmptyCoverIsAnImmediateConfirmedFallback() {
        val state = PlayerPalettePresentation()
        state.request("previous", seed(0xFF335588.toInt()))
        state.request("", null)
        assertNull(state.seed)
        assertTrue(state.ready)
    }

    @Test
    fun stalePaletteAndMissingImageResultsCannotReplaceTheCurrentSong() {
        val state = PlayerPalettePresentation()
        assertFalse(state.ready)
        val old = state.request("old", null)
        val next = seed(0xFFBB6644.toInt())
        state.request("next", next)
        state.resolve(old, seed(0xFF335588.toInt()))
        state.confirmMissingImage("old")
        assertSame(next, state.seed)
        assertTrue(state.ready)
    }

    @Test
    fun returningToTheSameCoverStillRejectsAnEarlierRequest() {
        val state = PlayerPalettePresentation()
        val old = state.request("same", null)
        state.request("other", null)
        val current = seed(0xFFBB6644.toInt())
        state.request("same", current)
        state.resolve(old, seed(0xFF335588.toInt()))
        assertSame(current, state.seed)
    }
}
