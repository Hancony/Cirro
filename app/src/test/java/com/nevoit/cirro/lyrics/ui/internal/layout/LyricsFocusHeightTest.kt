package com.nevoit.cirro.lyrics.ui.internal.layout

import com.nevoit.cirro.lyrics.ui.composable.list.LyricsLazyListState
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsListItem
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsScrollChain
import com.nevoit.cirro.lyrics.ui.internal.playback.FocusState
import androidx.compose.animation.core.spring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsFocusHeightTest {
    @Test
    fun earlyFollowCommitsBackingHeightOnceBeforeRealWordFocusChanges() {
        var focus = FocusState(0, listOf(0), null, false)
        val reads = IntArray(2)
        val items = List(2) { index ->
            LyricsListItem(
                key = index,
                estimatedHeightPx = if (index == 0) 180 else 80,
                focusHeightPx = {
                    reads[index]++
                    if (index in focus.layoutIndices) 100 else 0
                },
                focusLeadingHeightPx = { if (index in focus.layoutIndices) 60 else 0 },
            )
        }
        val state = LyricsLazyListState()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { focus }, { it })
        state.configure(items, 400, 0, 0, 1000, 1000)
        reads.fill(0)
        focus = focus.copy(followIndex = 1, layoutIndices = listOf(1))
        state.updateFocusHeights()
        assertEquals(listOf(0), focus.allIndices)
        assertEquals(80, state.heights.height(0))
        assertEquals(180, state.heights.height(1))
        assertEquals(80.0, state.heights.top(1), 0.0)
        assertEquals(2, reads.sum())
        reads.fill(0)
        focus = FocusState(1, listOf(1), null, false)
        state.updateFocusHeights()
        assertEquals(0, reads.sum())
        assertEquals(80.0, state.heights.top(1), 0.0)
    }

    @Test
    fun upperAndLowerBgvOccupancyIsCommittedAndCompensatedExactlyOnce() {
        var focused = false
        val state = LyricsLazyListState()
        val items = List(3) { index ->
            LyricsListItem(
                key = index,
                estimatedHeightPx = 80,
                focusHeightPx = if (index == 1) ({ if (focused) 100 else 0 }) else null,
                focusLeadingHeightPx = if (index == 1) ({ if (focused) 60 else 0 }) else null,
            )
        }
        state.focusHeightUpdates = LyricsFocusHeightUpdates(
            items, { FocusState(1, if (focused) listOf(1) else emptyList(), null, false) }, { it },
        )
        state.configure(items, 400, 0, 0, 1000, 1000)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        state.chain.retain(0, items.size)

        focused = true
        state.updateFocusHeights()
        assertEquals(180, state.heights.height(1))
        assertEquals(260.0, state.heights.top(2), 0.0)
        assertEquals(-60f, state.chain.leadingOffset(1), 0f)
        assertEquals(-100f, state.chain.offset(2), 0f)
        assertEquals(0f, state.chain.offset(0), 0f)
        state.updateFocusHeights()
        assertEquals(-60f, state.chain.leadingOffset(1), 0f)
        assertEquals(-100f, state.chain.offset(2), 0f)

        repeat(400) { state.chain.advance(0.005f) }
        focused = false
        state.updateFocusHeights()
        assertEquals(80, state.heights.height(1))
        assertEquals(160.0, state.heights.top(2), 0.0)
        assertEquals(60f, state.chain.leadingOffset(1), 0.001f)
        assertEquals(100f, state.chain.offset(2), 0.001f)
        assertTrue(state.chain.active)
    }

    @Test
    fun enteringWithAnAlreadyFocusedOwnerDoesNotAnimateInitialOccupancy() {
        val state = LyricsLazyListState()
        val items = listOf(LyricsListItem(
            key = 0,
            estimatedHeightPx = 180,
            focusHeightPx = { 100 },
            focusLeadingHeightPx = { 60 },
        ))
        state.configure(items, 400, 0, 0, 1000, 1000)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        state.chain.retain(0, items.size)
        state.updateFocusHeights()
        assertEquals(180, state.heights.height(0))
        assertEquals(0f, state.chain.leadingOffset(0), 0f)
        assertFalse(state.chain.active)
    }

    @Test
    fun introDotsMoveTheirOwnerAndFollowingLyricsThroughOneSpring() {
        var breathing = false
        val state = LyricsLazyListState()
        val items = List(3) { index ->
            LyricsListItem(
                key = index,
                estimatedHeightPx = 80,
                settledHeightPx = { 80 + if (index == 0 && breathing) 40 else 0 },
                breathingHeightPx = if (index == 0) ({ if (breathing) 40 else 0 }) else null,
            )
        }
        state.configure(items, 400, 0, 0, 1000, 1000)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        state.chain.retain(0, items.size)
        items.indices.forEach { state.chain.layoutAt(it, state.heights.top(it), 0.0) }

        breathing = true
        state.updateFocusHeights()
        assertEquals(120, state.heights.height(0))
        assertEquals(items[0].settledHeightPx?.invoke(), state.heights.height(0))
        assertEquals(120.0, state.heights.top(1), 0.0)
        assertEquals(-40f, state.chain.breathingOffset(0), 0f)
        assertEquals(-40f, state.chain.offset(1), 0f)
        items.indices.forEach { state.chain.layoutAt(it, state.heights.top(it), 0.0) }
        state.updateFocusHeights()
        assertEquals(-40f, state.chain.offset(1), 0f)
        repeat(400) {
            assertEquals(state.chain.breathingOffset(0), state.chain.offset(1), 0.001f)
            state.chain.advance(0.005f)
        }

        breathing = false
        state.updateFocusHeights()
        assertEquals(80, state.heights.height(0))
        assertEquals(80.0, state.heights.top(1), 0.0)
        assertEquals(40f, state.chain.breathingOffset(0), 0.001f)
        assertEquals(40f, state.chain.offset(1), 0.001f)
        items.indices.forEach { state.chain.layoutAt(it, state.heights.top(it), 0.0) }
        repeat(400) {
            assertEquals(state.chain.breathingOffset(0), state.chain.offset(1), 0.001f)
            state.chain.advance(0.005f)
        }
        assertEquals(0f, state.chain.breathingOffset(0), 0.1f)
        assertFalse(state.chain.active)
    }

    @Test
    fun dotsDisappearingAsLeadingBgvEntersPreservesBothDrawnPositions() {
        var focused = false
        val state = LyricsLazyListState()
        val items = List(3) { index ->
            LyricsListItem(
                key = index,
                estimatedHeightPx = if (index == 1) 120 else 80,
                focusHeightPx = if (index == 1) ({ if (focused) 60 else 0 }) else null,
                focusLeadingHeightPx = if (index == 1) ({ if (focused) 60 else 0 }) else null,
                breathingHeightPx = if (index == 1) ({ if (focused) 0 else 40 }) else null,
            )
        }
        state.configure(items, 400, 0, 0, 1000, 1000)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        state.chain.retain(0, items.size)
        assertFalse(state.chain.active)

        focused = true
        state.updateFocusHeights()
        assertEquals(140, state.heights.height(1))
        assertEquals(-60f, state.chain.leadingOffset(1), 0f)
        assertEquals(40f, state.chain.breathingOffset(1), 0f)
        assertEquals(-20f, state.chain.offset(2), 0f)
        repeat(400) {
            assertEquals(
                state.chain.leadingOffset(1) + state.chain.breathingOffset(1),
                state.chain.offset(2),
                0.001f,
            )
            state.chain.advance(0.005f)
        }
        assertFalse(state.chain.active)
    }

    @Test
    fun interruptedDotEntranceContinuesFromTheCurrentDrawnPosition() {
        var breathing = false
        val state = LyricsLazyListState()
        val items = List(2) { index ->
            LyricsListItem(
                key = index,
                estimatedHeightPx = 80,
                breathingHeightPx = if (index == 0) ({ if (breathing) 40 else 0 }) else null,
            )
        }
        state.configure(items, 400, 0, 0, 1000, 1000)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        state.chain.retain(0, items.size)
        breathing = true
        state.updateFocusHeights()
        repeat(20) { state.chain.advance(0.005f) }
        val drawnOwnerContentTop = 40f + state.chain.breathingOffset(0)
        val drawnFollowingTop = state.heights.top(1) + state.chain.offset(1)

        breathing = false
        state.updateFocusHeights()
        assertEquals(drawnOwnerContentTop, state.chain.breathingOffset(0), 0.001f)
        assertEquals(drawnFollowingTop, state.heights.top(1) + state.chain.offset(1), 0.001)
        repeat(400) { state.chain.advance(0.005f) }
        assertEquals(80.0, state.heights.top(1), 0.0)
        assertFalse(state.chain.active)
    }

    @Test
    fun focusChangesReadOnlyEnteringAndLeavingOwnersEvenOnLongSeeks() {
        var focus = FocusState(1, listOf(1, 2), null, false)
        val reads = IntArray(200)
        val items = List(reads.size) { index ->
            LyricsListItem(
                key = index,
                estimatedHeightPx = 80 + if (index in focus.allIndices) 100 else 0,
                focusHeightPx = {
                    reads[index]++
                    if (index in focus.allIndices) 100 else 0
                },
                focusLeadingHeightPx = { if (index in focus.allIndices) 60 else 0 },
            )
        }
        val state = LyricsLazyListState()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { focus }, { it })
        state.configure(items, 400, 0, 0, 1000, 1000)
        reads.fill(0)

        focus = FocusState(2, listOf(2, 3), null, false)
        state.updateFocusHeights()
        assertEquals(listOf(1, 3), reads.indices.filter { reads[it] != 0 })
        assertEquals(80, state.heights.height(1))
        assertEquals(180, state.heights.height(2))
        assertEquals(180, state.heights.height(3))
        repeat(10) { state.updateFocusHeights() }
        assertEquals(2, reads.sum())

        reads.fill(0)
        focus = FocusState(150, listOf(150), null, false)
        state.updateFocusHeights()
        assertEquals(listOf(2, 3, 150), reads.indices.filter { reads[it] != 0 })
        assertEquals(80, state.heights.height(2))
        assertEquals(80, state.heights.height(3))
        assertEquals(180, state.heights.height(150))
        assertEquals(80.0 * 151 + 100, state.heights.top(151), 0.0)

        reads.fill(0)
        focus = FocusState(0, listOf(0), null, false)
        state.updateFocusHeights()
        assertEquals(listOf(0, 150), reads.indices.filter { reads[it] != 0 })
        assertEquals(180, state.heights.height(0))
        assertEquals(80, state.heights.height(150))
    }

    @Test
    fun incrementalDotsAndLeadingBgvPreserveCompensationWhenSourceIndicesHaveGaps() {
        var focus = FocusState(4, emptyList(), 4, false)
        val sources = listOf(0, 4, 7)
        val reads = IntArray(sources.size)
        val items = sources.mapIndexed { index, source ->
            LyricsListItem(
                key = source,
                estimatedHeightPx = if (source == 4) 120 else 80,
                focusHeightPx = {
                    reads[index]++
                    if (source in focus.allIndices) 60 else 0
                },
                focusLeadingHeightPx = { if (source in focus.allIndices) 60 else 0 },
                breathingHeightPx = {
                    if ((source == 0 && focus.activeIntro) || focus.activeInterludeIndex == source) 40 else 0
                },
            )
        }
        val state = LyricsLazyListState()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { focus }, sources::indexOf)
        state.configure(items, 400, 0, 0, 1000, 1000)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        state.chain.retain(0, items.size)
        reads.fill(0)

        focus = FocusState(4, listOf(4), null, false)
        state.updateFocusHeights()
        assertEquals(listOf(1), reads.indices.filter { reads[it] != 0 })
        assertEquals(140, state.heights.height(1))
        assertEquals(-60f, state.chain.leadingOffset(1), 0f)
        assertEquals(40f, state.chain.breathingOffset(1), 0f)
        assertEquals(-20f, state.chain.offset(2), 0f)
        state.updateFocusHeights()
        assertEquals(1, reads.sum())
        assertEquals(-20f, state.chain.offset(2), 0f)

        repeat(400) { state.chain.advance(0.005f) }
        reads.fill(0)
        focus = FocusState(0, emptyList(), null, true)
        state.updateFocusHeights()
        assertEquals(listOf(0, 1), reads.indices.filter { reads[it] != 0 })
        assertEquals(120, state.heights.height(0))
        assertEquals(80, state.heights.height(1))
        assertEquals(-40f, state.chain.breathingOffset(0), 0f)
        assertEquals(60f, state.chain.leadingOffset(1), 0.001f)
    }

    @Test
    fun replacingItemsReinitializesTheIncrementalBaseline() {
        var focus = FocusState(0, listOf(0), null, false)
        val state = LyricsLazyListState()
        fun items() = List(2) { index ->
            LyricsListItem(
                key = index,
                estimatedHeightPx = 80 + if (index in focus.allIndices) 100 else 0,
                focusHeightPx = { if (index in focus.allIndices) 100 else 0 },
            )
        }
        val first = items()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(first, { focus }, { it })
        state.configure(first, 400, 0, 0, 1000, 1000)
        state.chain.configure(first.size, null, 0.0, 1000)
        state.chain.retain(0, first.size)
        state.updateFocusHeights()
        assertEquals(1f, state.chain.vocalProgress(0), 0f)
        focus = FocusState(1, listOf(1), null, false)
        val replacement = items()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(replacement, { focus }, { it })
        state.configure(replacement, 400, 0, 0, 1000, 1000)
        state.updateFocusHeights()
        assertEquals(80, state.heights.height(0))
        assertEquals(180, state.heights.height(1))
        assertEquals(0f, state.chain.vocalProgress(0), 0f)
        assertEquals(1f, state.chain.vocalProgress(1), 0f)

        focus = FocusState(0, listOf(0), null, false)
        state.updateFocusHeights()
        assertEquals(180, state.heights.height(0))
        assertEquals(80, state.heights.height(1))
    }
}

class LyricsLayoutTransitionTest {
    @Test
    fun balancedHandoffPreservesPositionsWithoutMovingRowsAfterBothOwners() {
        val chain = chain()
        chain.initializeVocalTargets(intArrayOf(0, 100, 0, 0, 0))
        repeat(5) { chain.layoutAt(it, it * 80.0 + if (it > 1) 100 else 0, 0.0) }
        chain.applyLayoutTransition(LyricsLayoutTransition(
            listOf(change(1, 100, 0), change(3, 0, 100)), 4, 0, null,
        ))
        assertEquals(100f, chain.offset(2), 0f)
        assertEquals(100f, chain.offset(3), 0f)
        assertEquals(0f, chain.offset(4), 0f)
        assertEquals(1f, chain.vocalProgress(1), 0f)
        assertEquals(0f, chain.vocalProgress(3), 0f)
        chain.layoutAt(2, 160.0, 0.0)
        assertEquals(100f, chain.offset(2), 0f)
        repeat(10) { chain.advance(0.005f) }
        assertTrue(chain.vocalProgress(1) in 0f..0.99f)
        assertTrue(chain.vocalProgress(3) > 0f)
        assertTrue(chain.offset(2) < 100f)
        assertEquals(0f, chain.offset(4), 0f)
        repeat(1000) { chain.advance(0.005f) }
        assertFalse(chain.active)
        assertEquals(0f, chain.vocalProgress(1), 0f)
        assertEquals(1f, chain.vocalProgress(3), 0f)
    }

    @Test
    fun reversingHandoffPreservesCurrentAppearanceAndDrawnPosition() {
        val chain = chain()
        chain.initializeVocalTargets(IntArray(5))
        chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(1, 0, 100)), -1, 0, null))
        repeat(20) { chain.advance(0.005f) }
        val progress = chain.vocalProgress(1)
        val drawnTop = 260f + chain.offset(2)
        chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(1, 100, 0)), -1, 0, null))
        assertEquals(progress, chain.vocalProgress(1), 0f)
        assertEquals(drawnTop, 160f + chain.offset(2), 0.001f)
        repeat(1000) { chain.advance(0.005f) }
        assertFalse(chain.active)
        assertEquals(0f, chain.vocalProgress(1), 0f)
        assertEquals(0f, chain.offset(2), 0f)
    }

    @Test
    fun manualScrollKeepsAnExitingVocalAliveEvenWithoutScrollChain() {
        for (config in listOf(null, LyricsScrollChain.of(300f, 0.3f))) {
            val chain = chain(config)
            chain.initializeVocalTargets(intArrayOf(0, 100, 0, 0, 0))
            chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(1, 100, 0)), -1, 0, null))
            chain.advance(0.02f)
            val beforeScroll = chain.vocalProgress(1)
            assertTrue(beforeScroll in 0f..0.99f)
            chain.moveTo(50.0, cascade = false)
            assertEquals(beforeScroll, chain.vocalProgress(1), 0f)
            assertTrue(chain.active)
            assertEquals(0, chain.retentionExtentPx())
            assertFalse(chain.advance(0.02f))
            assertTrue(chain.vocalProgress(1) < beforeScroll)
            repeat(300) { chain.advance(0.005f) }
            assertFalse(chain.active)
            assertEquals(0f, chain.vocalProgress(1), 0f)
        }
    }

    @Test
    fun recyclingAndRetargetingBeforeAFrameDoesNotDuplicateVocalWork() {
        val chain = chain(null)
        chain.initializeVocalTargets(IntArray(5))
        // Re-enter before stale work is removed, then retarget the same owner again.
        repeat(20) {
            chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(1, 0, 100)), -1, 0, null))
            chain.retain(2, 5)
            chain.retain(0, 5)
            assertEquals(1f, chain.vocalProgress(1), 0f)
            chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(1, 100, 0)), -1, 0, null))
        }
        repeat(300) { chain.advance(0.005f) }
        assertFalse(chain.active)
        assertEquals(0f, chain.vocalProgress(1), 0f)
    }

    @Test
    fun invalidatingSameSizeSourceDiscardsOldWorkAndAllowsNewTransitions() {
        val chain = chain(null)
        chain.initializeVocalTargets(IntArray(5))
        chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(1, 0, 100)), -1, 0, null))
        chain.advance(0.02f)
        chain.invalidateVocalTargets()
        chain.reset(0.0)
        chain.initializeVocalTargets(intArrayOf(0, 100, 0, 0, 0))
        assertEquals(1f, chain.vocalProgress(1), 0f)
        chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(1, 100, 0)), -1, 0, null))
        chain.advance(0.02f)
        assertTrue(chain.vocalProgress(1) < 1f)
        repeat(300) { chain.advance(0.005f) }
        assertFalse(chain.active)
        assertEquals(0f, chain.vocalProgress(1), 0f)
    }

    @Test
    fun vocalEntranceTailStopsRequestingLayoutAfterGeometrySettles() {
        val chain = chain()
        chain.initializeVocalTargets(IntArray(5))
        chain.applyLayoutTransition(LyricsLayoutTransition(
            listOf(change(1, 0, 100)), -1, 0, spring(stiffness = 300f, dampingRatio = 1f),
        ))
        var requestedLayout = true
        var frames = 0
        while (requestedLayout && frames++ < 1000) requestedLayout = chain.advance(0.005f)
        assertFalse(requestedLayout)
        assertTrue(chain.active)
        val progress = chain.vocalProgress(1)
        assertFalse(chain.advance(0.02f))
        assertTrue(chain.vocalProgress(1) != progress)
        assertEquals(0, chain.retentionExtentPx())
        repeat(1000) { assertFalse(chain.advance(0.005f)) }
        assertFalse(chain.active)
        assertEquals(1f, chain.vocalProgress(1), 0f)
    }

    @Test
    fun nativeLayoutDelayIsRelativeToVisibleRowsRatherThanSongIndex() {
        val chain = LyricsScrollChainState().apply {
            configure(200, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
            retain(98, 106)
            initializeVocalTargets(IntArray(200))
        }
        chain.applyLayoutTransition(LyricsLayoutTransition(
            listOf(change(99, 0, 60)), -1, 100, spring(stiffness = 300f, dampingRatio = 1f),
        ))
        chain.advance(0.02f)
        assertTrue(chain.offset(100) > -60f)
        assertEquals(chain.offset(100), chain.offset(101), 0f)
        assertEquals(-60f, chain.offset(102), 0f)
        repeat(1000) { chain.advance(0.005f) }
        assertFalse(chain.active)
    }

    @Test
    fun longSongHandoffOnlyReadsChangedOwnersAndFramesNeverReadHeights() {
        var focus = FocusState(5000, listOf(5000), null, false)
        val reads = IntArray(10_000)
        val items = List(reads.size) { index -> LyricsListItem(
            key = index,
            estimatedHeightPx = 80 + if (index == 5000) 100 else 0,
            focusHeightPx = { reads[index]++; if (index in focus.layoutIndices) 100 else 0 },
        ) }
        val state = LyricsLazyListState()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { focus }, { it })
        state.configure(items, 400, 0, 0, 1000, 1000)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        state.chain.retain(4995, 5015)
        state.updateFocusHeights()
        reads.fill(0)
        focus = FocusState(5001, listOf(5001), null, false)
        state.updateFocusHeights()
        assertEquals(listOf(5000, 5001), reads.indices.filter { reads[it] != 0 })
        repeat(1000) { state.chain.advance(0.005f) }
        assertEquals(2, reads.sum())
        assertEquals(20, state.chain.retainedCount)
        assertEquals(1f, state.chain.vocalProgress(5001), 0f)
        assertFalse(state.chain.active)
    }

    @Test
    fun offscreenLaterOwnerDoesNotStartVisibleGeometryOrAppearanceAnimation() {
        val chain = LyricsScrollChainState().apply {
            configure(10_000, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
            retain(0, 20)
            initializeVocalTargets(IntArray(10_000))
        }
        chain.applyLayoutTransition(LyricsLayoutTransition(listOf(change(9000, 0, 100)), -1, 0, null))
        assertFalse(chain.active)
        assertEquals(1f, chain.vocalProgress(9000), 0f)
        assertEquals(0, chain.retentionExtentPx())
    }

    private fun change(index: Int, from: Int, to: Int) =
        LyricsLayoutChange(index, 80 + from, 80 + to, from, to, 0, 0)

    private fun chain(config: LyricsScrollChain? = LyricsScrollChain.of(300f, 0.3f)) =
        LyricsScrollChainState().apply {
            configure(5, config, 0.0, 1000)
            retain(0, 5)
        }
}
