package com.nevoit.cirro.lyrics.ui.internal.layout

import androidx.compose.animation.core.spring
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsScrollChain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsScrollChainStateTest {
    @Test
    fun releasingAnOldLayoutTargetPreservesPresentationAndMomentum() {
        val state = chain()
        state.applyLayoutTransition(LyricsLayoutTransition(
            listOf(LyricsLayoutChange(2, 140, 80, 0, 0, 0, -60)), 2, 2,
            spring(stiffness = 300f, dampingRatio = 1f), followIndex = 2,
        ))
        state.followLayoutTo(100.0, 2)
        state.advance(0.02f)
        val before = state.offset(2)
        val breathing = state.breathingOffset(2)
        assertTrue(before < 0f)
        state.followLayoutTo(200.0, 3)
        assertEquals(before, state.offset(2), 0f)
        assertEquals(breathing, state.breathingOffset(2), 0f)
        state.advance(0.001f)
        assertTrue("Momentum must survive releasing the old constraint", state.offset(2) < before)
    }

    @Test
    fun nativeLayoutUsesItsFinalScrollDestinationBeforeTheGlobalScrollReachesIt() {
        val state = chain()
        state.applyLayoutTransition(LyricsLayoutTransition(
            listOf(LyricsLayoutChange(2, 80, 140, 0, 60, 60, 0)), -1, 2,
            spring(stiffness = 300f, dampingRatio = 1f),
        ))
        state.followLayoutTo(100.0, -1)
        assertTrue("retention must include the future destination before velocity exists", state.retentionExtentPx() >= 200)
        state.advance(0.02f)
        assertTrue("placement must not wait for the animated base", state.offset(2) < 0f)
        val contentPosition = state.offset(2) + state.leadingOffset(2)
        state.moveTo(40.0, cascade = true)
        assertEquals(contentPosition, state.offset(2) - 40f + state.leadingOffset(2), 0.001f)
    }

    @Test
    fun rebasingANativeLayoutMovesItsDestinationWithoutChangingTheTrajectory() {
        fun moving() = chain().apply {
            applyLayoutTransition(LyricsLayoutTransition(
                listOf(LyricsLayoutChange(2, 80, 140, 0, 60, 60, 0)), -1, 2,
                spring(stiffness = 300f, dampingRatio = 1f),
            ))
            followLayoutTo(100.0, -1)
            advance(0.02f)
        }
        val original = moving()
        val rebased = moving()
        rebased.rebase(50.0)
        repeat(100) {
            original.advance(0.005f)
            rebased.advance(0.005f)
            assertEquals(original.offset(2), rebased.offset(2), 0.001f)
            assertEquals(original.leadingOffset(2), rebased.leadingOffset(2), 0.001f)
        }
    }

    @Test
    fun delayedFirstWordMovesMoreSlowlyAtStart() {
        val ordinary = chain()
        val delayed = chain()
        delayed.focusAt(2, bounceIndex = 2)
        ordinary.moveTo(100.0, cascade = true)
        delayed.moveTo(100.0, cascade = true)
        repeat(8) {
            ordinary.advance(0.005f)
            delayed.advance(0.005f)
        }
        assertTrue(delayed.offset(2) > ordinary.offset(2) + 1f)
        assertTrue(delayed.offset(1) > 1f)
        assertEquals(ordinary.offset(0), delayed.offset(0), 0f)
    }

    @Test
    fun delayedFirstWordAddsOvershootToLeavingIncomingAndFollowingSprings() {
        val config = LyricsScrollChain.of(300f, 0.3f).copy(coupling = 0f)
        val ordinary = chain(config)
        val delayed = chain(config)
        delayed.focusAt(2, bounceIndex = 2)
        ordinary.moveTo(100.0, cascade = true)
        delayed.moveTo(100.0, cascade = true)
        val ordinaryMinimum = FloatArray(4)
        val delayedMinimum = FloatArray(4)
        repeat(400) {
            ordinary.advance(0.005f)
            delayed.advance(0.005f)
            for (index in 1..3) {
                ordinaryMinimum[index] = minOf(ordinaryMinimum[index], ordinary.offset(index))
                delayedMinimum[index] = minOf(delayedMinimum[index], delayed.offset(index))
            }
            assertEquals(ordinary.offset(0), delayed.offset(0), 0f)
        }
        for (index in 1..3) {
            assertTrue(delayedMinimum[index] < ordinaryMinimum[index] - 0.1f)
            assertEquals(0f, delayed.offset(index), 0.1f)
        }
    }

    @Test
    fun leavingLineAndIncomingLineKeepASeparateSpringResponse() {
        val delayed = chain()
        delayed.focusAt(2, bounceIndex = 2)
        delayed.moveTo(100.0, cascade = true)
        assertEquals(100f, delayed.offset(1), 0f)
        assertEquals(100f, delayed.offset(2), 0f)
        repeat(20) { delayed.advance(0.005f) }
        assertTrue(delayed.offset(2) > delayed.offset(1) + 1f)
        assertEquals(0f, delayed.offset(0), 0f)
        repeat(600) { delayed.advance(0.005f) }
        for (index in 1..3) assertEquals(0f, delayed.offset(index), 0.1f)
    }

    @Test
    fun glideDoesNotAddBounceToLeavingLine() {
        val ordinary = chain()
        val delayed = chain()
        ordinary.follow(glide = true)
        delayed.follow(glide = true)
        ordinary.focusAt(2)
        delayed.focusAt(2, bounceIndex = 2)
        ordinary.moveTo(100.0, cascade = true)
        delayed.moveTo(100.0, cascade = true)
        repeat(200) {
            ordinary.advance(0.005f)
            delayed.advance(0.005f)
            for (index in 0..3) assertEquals(ordinary.offset(index), delayed.offset(index), 0f)
        }
    }

    @Test
    fun ordinaryFocusRestoresOriginalSpringResponse() {
        val ordinary = chain()
        val delayed = chain()
        delayed.focusAt(2, bounceIndex = 2)
        delayed.focusAt(2)
        ordinary.moveTo(100.0, cascade = true)
        delayed.moveTo(100.0, cascade = true)
        repeat(200) {
            ordinary.advance(0.005f)
            delayed.advance(0.005f)
            for (index in 0..3) assertEquals(ordinary.offset(index), delayed.offset(index), 0f)
        }
    }

    @Test
    fun leadingBgvAndFollowingItemsUseTheSameOccupancySpring() {
        val state = chain()
        state.applyLayoutTransition(testLayoutTransition(2, delta = 60, leading = 60))
        assertEquals(-60f, state.leadingOffset(2), 0f)
        assertEquals(0f, state.offset(2), 0f)
        assertEquals(0f, state.leadingOffset(3), 0f)
        repeat(400) {
            assertEquals(state.offset(3), state.leadingOffset(2), 0.001f)
            state.advance(0.005f)
        }
        assertEquals(0f, state.leadingOffset(2), 0.1f)
        assertFalse(state.active)
    }

    @Test
    fun collapsingLeadingBgvKeepsTheOwnersContentAtItsDrawnPosition() {
        val state = chain()
        state.applyLayoutTransition(testLayoutTransition(2, leading = 60))
        repeat(20) { state.advance(0.005f) }
        val drawnContentTop = 60f + state.leadingOffset(2)
        state.applyLayoutTransition(testLayoutTransition(2, leading = -60))
        assertEquals(drawnContentTop, state.leadingOffset(2), 0.001f)
        repeat(400) { state.advance(0.005f) }
        assertEquals(0f, state.leadingOffset(2), 0.1f)
        assertFalse(state.active)
    }

    @Test
    fun leadingOccupancyContinuesWhileTheListFollowsPlayback() {
        val state = chain()
        state.applyLayoutTransition(testLayoutTransition(2, leading = 60))
        state.moveTo(100.0, cascade = true)
        assertTrue(state.active)
        assertEquals(-60f, state.leadingOffset(2), 0f)
        repeat(20) { state.advance(0.005f) }
        assertTrue(state.leadingOffset(2) > -60f)
        assertTrue(state.leadingOffset(2) < 0f)
    }

    @Test
    fun resetAndRecycledItemsDiscardLeadingAndBreathingOffsets() {
        val state = chain()
        state.applyLayoutTransition(testLayoutTransition(2, leading = 60, breathing = 40))
        state.reset(0.0)
        assertEquals(0f, state.leadingOffset(2), 0f)
        assertEquals(0f, state.breathingOffset(2), 0f)
        state.applyLayoutTransition(testLayoutTransition(2, leading = 60, breathing = 40))
        state.retain(0, 2)
        state.retain(0, 4)
        assertEquals(0f, state.leadingOffset(2), 0f)
        assertEquals(0f, state.breathingOffset(2), 0f)
    }

    private fun chain(config: LyricsScrollChain = LyricsScrollChain.of(300f, 0.3f)) =
        LyricsScrollChainState().apply {
        configure(4, config, 0.0, 1000)
        retain(0, 4)
        follow(glide = false)
        focusAt(2)
    }
}

internal fun testLayoutTransition(index: Int, delta: Int = 0, leading: Int = 0, breathing: Int = 0) =
    LyricsLayoutTransition(listOf(LyricsLayoutChange(
        index, (-delta).coerceAtLeast(0), delta.coerceAtLeast(0), 0, 0, leading, breathing,
    )), -1, 0, null)
