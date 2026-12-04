package com.nevoit.cirro.playback.vinyl

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PlayerVinylArtworkStateTest {
    @Test
    fun preparingTheNextRecordKeepsTheCompletePreviousRecord() {
        val state = PlayerVinylArtworkState()
        val previous = ColorPainter(Color.Red)
        state.publish(state.request("first"), "first", previous)
        state.request("second")
        assertSame(previous, state.painter)
    }

    @Test
    fun aLateResultCannotReplaceTheNewerRecord() {
        val state = PlayerVinylArtworkState()
        val first = state.request("first")
        val next = state.request("next")
        val current = ColorPainter(Color.Blue)
        state.publish(next, "next", current)
        state.publish(first, "first", ColorPainter(Color.Red))
        assertSame(current, state.painter)
    }

    @Test
    fun returningToTheSameCoverDoesNotAcceptItsCancelledRequest() {
        val state = PlayerVinylArtworkState()
        val first = state.request("same")
        state.request("other")
        state.request("same")
        state.publish(first, "same", ColorPainter(Color.Red))
        assertNull(state.painter)
    }
}
