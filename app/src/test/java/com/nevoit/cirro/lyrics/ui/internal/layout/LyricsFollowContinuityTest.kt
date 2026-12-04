package com.nevoit.cirro.lyrics.ui.internal.layout

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.MonotonicFrameClock
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsLazyListState
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsListItem
import com.nevoit.cirro.lyrics.ui.internal.playback.FocusState
import com.nevoit.cirro.lyrics.core.model.SyncedLyrics
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeAlignment
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeLine
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeSyllable
import com.nevoit.cirro.lyrics.ui.internal.playback.LyricsPlaybackTimeline
import com.nevoit.cirro.lyrics.ui.internal.playback.AppleLyricsTiming
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLyrics
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsScrollChain
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class LyricsFollowContinuityTest {
    @Test fun measuringNewFocusBeforeFollowingKeepsItsFreshLayoutPlan() = runBlocking {
        var focus = FocusState(2, listOf(2), null, false, followGapSeconds = 0.75)
        val items = List(10) { index ->
            val vocal = { if (index == 3 && 3 in focus.layoutIndices) 60 else 0 }
            LyricsListItem(index, 80, settledHeightPx = { 80 + vocal() },
                focusHeightPx = vocal, focusLeadingHeightPx = vocal)
        }
        val state = LyricsLazyListState()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { focus }, { it })
        state.configure(items, 400, 0, 0, 1000, 500)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 500)
        state.chain.retain(0, items.size)
        state.retainedFirst = 0
        state.retainedEnd = items.size
        state.tryPlacementScroll = { state.updateRange(0, 1000, 500); true }
        withContext(object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
        }) { state.animateFollowToItem(2, 2, true, androidx.compose.animation.core.snap()) }
        repeat(600) { state.chain.advance(0.005f) }
        focus = FocusState(3, listOf(3), null, false, followGapSeconds = 0.75)
        state.updateFocusHeights()
        assertEquals(2, state.followAnchorIndex)
        val frames = Channel<Long>()
        val follow = launch(object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.receive())
        }, start = CoroutineStart.UNDISPATCHED) {
            state.animateFollowToItem(3, 3, true, AppleLyricsTiming.spring(0.75))
        }
        state.chain.advance(0.02f)
        assertEquals("The global scroll is still awaiting its first frame", 160.0, state.position, 0.001)
        assertTrue("The new geometry must already approach its own final target", state.chain.offset(3) < 0f)
        follow.cancelAndJoin()
        frames.close()
        Unit
    }

    @Test fun nextLyricRestoresCascadingAfterBreathingSpaceCollapses() = runBlocking {
        var focus = FocusState(2, emptyList(), 2, false, followGapSeconds = 0.75)
        val items = List(10) { index ->
            val breathing = { if (index == 2 && focus.activeInterludeIndex == 2) 60 else 0 }
            LyricsListItem(index, 80 + breathing(), settledHeightPx = { 80 + breathing() },
                focusHeightPx = { 0 }, breathingHeightPx = breathing)
        }
        val state = LyricsLazyListState()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { focus }, { it })
        state.configure(items, 400, 0, 0, 1000, 500)
        state.chain.configure(items.size, LyricsScrollChain.of(300f, 0.3f), 0.0, 500)
        state.chain.retain(0, items.size)
        state.retainedFirst = 0
        state.retainedEnd = items.size
        state.tryPlacementScroll = { state.updateRange(0, 1000, 500); true }
        val clock = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
        }
        withContext(clock) { state.animateFollowToItem(2, 2, true, androidx.compose.animation.core.snap()) }
        repeat(600) { state.chain.advance(0.005f) }
        focus = FocusState(2, listOf(2), null, false, followGapSeconds = 0.75)
        state.updateFocusHeights()
        repeat(120) { state.chain.advance(0.005f) }
        assertTrue("The next lyric arrives while the breathing geometry is still finishing", state.chain.active)
        focus = FocusState(3, listOf(3), null, false, followGapSeconds = 0.0)
        withContext(clock) { state.animateFollowToItem(3, 3, true, androidx.compose.animation.core.snap()) }
        repeat(24) { state.chain.advance(0.005f) }
        val separation = kotlin.math.abs(state.chain.offset(4) - state.chain.offset(5))
        assertTrue("Following rows must retain their individual spring response; difference=$separation", separation > 2f)
        Unit
    }

    @Test fun supernaturalLeadingBgvHandoffKeepsContinuousCoordinates() {
        for (backgroundHeight in listOf(40, 80, 160)) checkSupernaturalHandoff(backgroundHeight)
    }

    private fun checkSupernaturalHandoff(backgroundHeight: Int) = runBlocking {
        // Timing from supernatural.ttml L46-L50: the leading BGV starts 484 ms before the main vocal.
        fun line(start: Int, end: Int, wordStart: Int = start, primaryEnd: Int = end, bg: Boolean = false) =
            KaraokeLine.MainKaraokeLine(
                listOf(KaraokeSyllable("main", wordStart, primaryEnd)), null, KaraokeAlignment.Start,
                start, end, accompanimentLines = if (bg) listOf(KaraokeLine.AccompanimentKaraokeLine(
                    listOf(KaraokeSyllable("background", start, end)), null, KaraokeAlignment.Start, start, end,
                )) else null, primaryVocalsEnd = primaryEnd,
            )
        val sources = listOf(
            line(140936, 144571), line(143079, 144944),
            line(144944, 150233, 145428, 149145, true), line(149359, 151324),
            line(151222, 156323, 151859, 156127, true),
        )
        val timeline = LyricsPlaybackTimeline(SyncedLyrics(sources, predictiveTiming = true), PreparedLyrics(List(5) { null }))
        timeline.update(142000, discontinuity = true)
        val state = LyricsLazyListState()
        val items = List(5) { index -> LyricsListItem(
            index, 80,
            settledHeightPx = { 80 + if (index == 2 && index in timeline.focus.value.layoutIndices) backgroundHeight else 0 },
            focusHeightPx = { if (index == 2 && index in timeline.focus.value.layoutIndices) backgroundHeight else 0 },
            focusLeadingHeightPx = { if (index == 2 && index in timeline.focus.value.layoutIndices) backgroundHeight else 0 },
            preserveAnchorOnHeightChange = false,
        ) }
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { timeline.focus.value }, { it })
        state.configure(items, 400, 0, 0, 1000, 500)
        state.chain.configure(5, LyricsScrollChain.of(300f, 0.3f), 0.0, 500)
        state.chain.retain(0, 5)
        state.retainedFirst = 0
        state.retainedEnd = 5
        state.tryPlacementScroll = { state.updateRange(0, 1000, 500); true }
        state.updateFocusHeights()
        repeat(5) { state.chain.layoutAt(it, state.heights.top(it), 0.0) }
        val frames = Channel<Long>(Channel.CONFLATED)
        val clock = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.receive())
        }
        var follow: Job? = null
        var previousRequest: Triple<Int, Int, Int>? = null
        var previous = 0.0
        var worst = 0.0
        var entranceStart: Double? = null
        var entrancePeak = Double.NEGATIVE_INFINITY
        var entranceBottom = Double.POSITIVE_INFINITY
        for (millis in 142000..147000 step 8) {
            timeline.update(millis)
            state.updateFocusHeights()
            val focus = timeline.focus.value
            val request = Triple(focus.followIndex, focus.followEndIndex, state.followGeometryRevision)
            if (request != previousRequest) {
                follow?.cancelAndJoin()
                follow = launch(clock, start = CoroutineStart.UNDISPATCHED) {
                    state.animateFollowToItem(request.first, request.second, true,
                        AppleLyricsTiming.spring(focus.followGapSeconds ?: 0.0))
                }
                previousRequest = request
            }
            frames.send((millis - 142000) * 1_000_000L)
            yield()
            state.chain.advance(0.008f)
            state.updateRange(0, 1000, 500)
            repeat(5) { state.chain.layoutAt(it, state.heights.top(it), 0.0, !state.predictedFollowActive) }
            val entering = 2 in focus.layoutIndices
            val leading = if (entering) backgroundHeight else 0
            val ideal = state.heights.top(2) - state.position + state.chain.offset(2) + leading + state.chain.leadingOffset(2)
            val placedY = (state.heights.top(2) - state.position).roundToInt()
            val drawn = (placedY + lyricsPlacementTranslation(
                state.heights.top(2), state.position, placedY, state.chain.offset(2),
            ) + leading + state.chain.leadingOffset(2)).toDouble()
            assertEquals("integer placement must preserve the planned subpixel coordinate", ideal, drawn, 0.001)
            if (millis > 142000) worst = maxOf(worst, kotlin.math.abs(drawn - previous))
            if (entering) {
                if (entranceStart == null) entranceStart = previous
                entrancePeak = maxOf(entrancePeak, drawn)
                entranceBottom = minOf(entranceBottom, drawn)
            }
            previous = drawn
        }
        follow?.cancelAndJoin()
        frames.close()
        assertTrue("largest frame displacement: $worst", worst < 8.0)
        val from = requireNotNull(entranceStart)
        assertTrue("BGV height $backgroundHeight reversed at $entrancePeak", entrancePeak < maxOf(from, backgroundHeight.toDouble()) + 1.0)
        assertTrue("BGV height $backgroundHeight reversed at $entranceBottom", entranceBottom > minOf(from, backgroundHeight.toDouble()) - 1.0)
        assertEquals(backgroundHeight.toDouble(), previous, 0.01)
        Unit
    }

    @Test fun formalHandoffKeepsTheSameFollowRangeWithoutGeometryChange() {
        val early = FocusState(0, listOf(0), null, false, followIndex = 1)
        val formal = FocusState(1, listOf(1), null, false)
        assertEquals(early.followIndex, formal.followIndex)
        assertEquals(early.followEndIndex, formal.followEndIndex)
        var focus = early
        val items = List(3) { index ->
            LyricsListItem(index, 100, focusHeightPx = { 0 })
        }
        val state = LyricsLazyListState()
        state.focusHeightUpdates = LyricsFocusHeightUpdates(items, { focus }, { it })
        state.configure(items, 400, 0, 0, 1000, 1000)
        val revision = state.followGeometryRevision
        focus = formal
        state.updateFocusHeights()
        assertEquals(revision, state.followGeometryRevision)
    }

    @Test fun onlyChangesBeforeTheFollowedRowInvalidateItsDestination() = runBlocking {
        var beforeExtra = 0
        var afterExtra = 0
        val state = LyricsLazyListState()
        val items = List(6) { i -> LyricsListItem(
            i, 100, settledHeightPx = { 100 + when (i) { 0 -> beforeExtra; 5 -> afterExtra; else -> 0 } },
            focusHeightPx = { when (i) { 0 -> beforeExtra; 5 -> afterExtra; else -> 0 } },
        ) }
        state.configure(items, 400, 0, 0, 1000, 200)
        withContext(object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
        }) { state.animateFollowToItem(3, 3, false, androidx.compose.animation.core.snap()) }
        val revision = state.followGeometryRevision
        afterExtra = 40
        state.updateFocusHeights()
        assertEquals(revision, state.followGeometryRevision)
        beforeExtra = 40
        state.updateFocusHeights()
        assertEquals(revision + 1, state.followGeometryRevision)
        state.updateFocusHeights()
        assertEquals(revision + 1, state.followGeometryRevision)
    }

    @Test fun backingVocalRetargetKeepsCurrentSpeedAndReachesNewDestination() = checkRetarget(false)

    @Test fun manualScrollClearsVelocityBeforeFollowingResumes() = checkRetarget(true)

    private fun checkRetarget(manualInterruption: Boolean) = runBlocking {
        val frames = Channel<Long>(Channel.UNLIMITED)
        val clock = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.receive())
        }
        var extra = 80
        val items = List(8) { i -> LyricsListItem(
            i, 100 + if (i == 0) extra else 0,
            settledHeightPx = { 100 + if (i == 0) extra else 0 },
            focusHeightPx = { if (i == 0) extra else 0 },
        ) }
        val state = LyricsLazyListState()
        state.configure(items, 400, 0, 0, 1000, 200)
        state.retainedFirst = 0
        state.retainedEnd = items.size
        val spec = RecordingSpec()
        val first = launch(clock, start = CoroutineStart.UNDISPATCHED) {
            state.animateFollowToItem(5, 5, false, spec)
        }
        for (frame in 0..10) { frames.send(frame * 16_000_000L); yield() }
        assertTrue(state.position > 0)
        val before = state.position
        first.cancelAndJoin()
        if (manualInterruption) state.suspendChain()
        extra = 0
        state.updateFocusHeights()
        val correctionSpec = RecordingSpec()
        val correction = launch(clock, start = CoroutineStart.UNDISPATCHED) {
            state.animateFollowToItem(5, 5, false, correctionSpec, continueVelocity = true)
        }
        frames.send(176_000_000L)
        yield()
        if (manualInterruption) {
            assertEquals(0f, correctionSpec.initialVelocities.first(), 0f)
        } else {
            assertTrue("same-target correction must retain velocity", correctionSpec.initialVelocities.first() > 0f)
        }
        assertEquals("retarget starts at the currently drawn position", before, state.position, 0.001)
        for (frame in 12..300) { frames.send(frame * 16_000_000L); yield() }
        assertTrue("correction must finish", correction.isCompleted)
        assertEquals(500.0, state.position, 0.01)
        frames.close()
        Unit
    }

    private class RecordingSpec : AnimationSpec<Float> {
        val initialVelocities = mutableListOf<Float>()
        override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<Float, V>): VectorizedAnimationSpec<V> {
            val delegate = spring<Float>(dampingRatio = 1f, stiffness = 100f).vectorize(converter)
            return object : VectorizedAnimationSpec<V> by delegate {
                override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V {
                    initialVelocities += converter.convertFromVector(initialVelocity)
                    return delegate.getValueFromNanos(playTimeNanos, initialValue, targetValue, initialVelocity)
                }
            }
        }
    }
}
