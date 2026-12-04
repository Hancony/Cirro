package com.nevoit.cirro.lyrics.ui.internal.playback
import androidx.compose.ui.geometry.Rect
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLine
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow
import com.nevoit.cirro.lyrics.ui.preparation.RenderWindow
import com.nevoit.cirro.lyrics.ui.composable.lyrics.KaraokeBreathingDotsDefaults
import com.nevoit.cirro.lyrics.ui.internal.effects.PreparedBreathingDots

import com.nevoit.cirro.lyrics.core.model.SyncedLyrics
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeAlignment
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeLine
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeSyllable
import com.nevoit.cirro.lyrics.model.LyricsSource
import com.nevoit.cirro.lyrics.model.Lyrics
import com.nevoit.cirro.lyrics.model.LyricLine
import com.nevoit.cirro.lyrics.model.LyricSyllable
import com.nevoit.cirro.lyrics.model.SyncLevel
import com.nevoit.cirro.lyrics.parser.LrcLyricsParser
import com.nevoit.cirro.lyrics.parser.QrcLyricsParser
import com.nevoit.cirro.lyrics.ui.toSyncedLyrics
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotSame
import org.junit.Test
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver

class LyricsPlaybackTimelineTest {
    @Test
    fun ordinaryLyricsRequireMoreThanSevenSecondsForIntroAndInterludeDots() {
        for (gap in listOf(5001, 6999, 7000, 7001)) {
            val lyrics = Lyrics(LyricsSource.NETEASE, listOf(
                LyricLine(gap.toLong(), gap + 1000L, "First"),
                LyricLine(gap * 2 + 1000L, gap * 2 + 2000L, "Second"),
            ), SyncLevel.LINE).toSyncedLyrics(1)
            val timeline = LyricsPlaybackTimeline(lyrics, PreparedLyrics(listOf(null, null)))
            val expected = gap > 7000
            assertFalse(lyrics.predictiveTiming)
            assertEquals("Intro gap=$gap", expected, timeline.hasInterlude(0))
            assertEquals("Interlude gap=$gap", expected, timeline.hasInterlude(1))
            timeline.update(0)
            assertEquals(expected, timeline.focus.value.activeIntro)
            timeline.update(gap + 1001)
            assertEquals(if (expected) 1 else null, timeline.focus.value.activeInterludeIndex)
            assertEquals(timeline.interludeEnds[1], timeline.breathingEnd(1))
        }
    }

    @Test
    fun simultaneousLrcLinesReleaseFocusAtTheNextTimestamp() {
        val lyrics = LrcLyricsParser.parse(
            "[01:24.97]program\n[01:25.14]pro\n[01:25.14]pro (x2)\n" +
                "[01:25.31]pro (x3)\n[01:25.40]",
            LyricsSource.NETEASE,
        ).getOrThrow().toSyncedLyrics(1)
        val timeline = LyricsPlaybackTimeline(lyrics, PreparedLyrics(List(lyrics.lines.size) { null }))

        timeline.update(85140)
        assertEquals(listOf(1, 2), timeline.focus.value.allIndices)
        timeline.update(85310)
        assertEquals(listOf(3), timeline.focus.value.allIndices)
        assertEquals(3, timeline.focus.value.followIndex)
    }

    @Test
    fun waitBelowTwoHundredMillisDoesNotAddBounce() {
        val timeline = timeline(line(0, 1000), line(1199, 2200))
        timeline.update(1000)
        assertEquals(1, timeline.focus.value.firstIndex)
        assertFalse(timeline.focus.value.firstWordStartsLater)
    }

    @Test
    fun waitOfExactlyTwoHundredMillisAddsBounce() {
        val timeline = timeline(line(0, 1000), line(1200, 2200))
        timeline.update(1000)
        assertEquals(1, timeline.focus.value.firstIndex)
        assertTrue(timeline.focus.value.firstWordStartsLater)
        timeline.update(1200)
        assertTrue(timeline.focus.value.firstWordStartsLater)
    }

    @Test
    fun gapBeforeFirstWordKeepsBounceDecisionAfterWordStarts() {
        val timeline = timeline(line(0, 1000), line(1500, 2500))
        timeline.update(999)
        assertEquals(0, timeline.focus.value.firstIndex)
        timeline.update(1000)
        assertEquals(1, timeline.focus.value.firstIndex)
        assertTrue(timeline.focus.value.firstWordStartsLater)
        timeline.update(1500)
        assertTrue(timeline.focus.value.firstWordStartsLater)
    }

    @Test
    fun simultaneousFirstWordDoesNotAddBounce() {
        val timeline = timeline(line(0, 1000), line(1000, 2000))
        timeline.update(1000)
        assertEquals(1, timeline.focus.value.firstIndex)
        assertFalse(timeline.focus.value.firstWordStartsLater)
    }

    @Test
    fun overlappingFirstWordDoesNotAddBounce() {
        val timeline = timeline(line(0, 1000), line(800, 1800))
        timeline.update(1000)
        assertEquals(1, timeline.focus.value.firstIndex)
        assertFalse(timeline.focus.value.firstWordStartsLater)
    }

    @Test
    fun firstWordInsideLineCanStartAfterLineChange() {
        val next = line(1000, 2000).copy(syllables = listOf(
            KaraokeSyllable(" ", 1000, 1100),
            KaraokeSyllable("word", 1200, 2000),
        ))
        val timeline = timeline(line(0, 1000), next)
        timeline.update(1000)
        assertTrue(timeline.focus.value.firstWordStartsLater)
    }

    @Test
    fun nextOrdinaryLineClearsDelayedFirstWordDecision() {
        val timeline = timeline(line(0, 1000), line(1500, 2500), line(2500, 3500))
        timeline.update(1000)
        assertTrue(timeline.focus.value.firstWordStartsLater)
        timeline.update(2500)
        assertEquals(2, timeline.focus.value.firstIndex)
        assertFalse(timeline.focus.value.firstWordStartsLater)
    }

    private fun timeline(vararg lines: KaraokeLine): LyricsPlaybackTimeline =
        LyricsPlaybackTimeline(SyncedLyrics(lines.toList()), PreparedLyrics(List(lines.size) { null }))

    private fun line(start: Int, end: Int) = KaraokeLine.MainKaraokeLine(
        syllables = listOf(KaraokeSyllable("word", start, end)),
        translation = null,
        alignment = KaraokeAlignment.Start,
        start = start,
        end = end,
    )
}

class AppleLyricsTimingTest {
    @Test fun allSourcesSharePredictionAndBreathingTimingWhenWordsAreTimed() {
        val parsed = QrcLyricsParser.parse(
            "[0,4000]Hold(0,4000)\n[4500,1500]On(4500,1500)\n[15000,2000]Again(15000,2000)",
        ).getOrThrow()
        for (source in LyricsSource.entries) {
            val lyrics = parsed.copy(source = source).toSyncedLyrics(1)
            val rows = lyrics.lines.map { prepared(it as KaraokeLine) }
            val timeline = LyricsPlaybackTimeline(lyrics, PreparedLyrics(rows))
            assertTrue("Prediction enabled for $source", timeline.state.predictiveTiming)
            for (time in 0..3400) timeline.update(time)
            assertEquals(listOf(0), timeline.focus.value.allIndices)
            val firstRow = timeline.state.row(rows[0].rows.single())
            val finishAt = firstRow.finishAt.value
            assertTrue("Finish prediction for $source", finishAt != null && finishAt < 3400)
            for (time in 3401..4000) timeline.update(time)
            assertEquals("Repeated finish predictions keep the same start", finishAt, firstRow.finishAt.value)
            assertEquals("Early follow for $source", listOf(1), timeline.focus.value.allIndices)
            assertTrue(timeline.hasInterlude(2))
            assertEquals(6100, timeline.interludeStarts[2])
            val visualEnd = timeline.breathingEnd(2)
            assertTrue(visualEnd < 15000)
            val dots = PreparedBreathingDots(timeline.interludeStarts[2], visualEnd, KaraokeBreathingDotsDefaults())
            for (time in 4001..visualEnd) timeline.update(time)
            assertEquals(2, timeline.focus.value.activeInterludeIndex)
            assertEquals(0f, dots.alpha(dots.elapsed(visualEnd)), 0f)
            timeline.update(visualEnd + 1)
            assertEquals(null, timeline.focus.value.activeInterludeIndex)
            assertEquals(listOf(2), timeline.focus.value.allIndices)
            for (time in visualEnd + 2..18000) timeline.update(time)
            assertEquals("Final row keeps its own sweep for $source", null,
                timeline.state.row(rows.last().rows.single()).finishAt.value)
            timeline.update(1000, discontinuity = true)
            assertEquals(listOf(0), timeline.focus.value.allIndices)
            assertEquals(null, firstRow.finishAt.value)
        }
    }

    @Test fun inferredEndsInMixedLyricsCannotTriggerEarlyReleaseOrFinish() {
        val lyrics = Lyrics(LyricsSource.QQ, listOf(
            LyricLine(0, 4000, "Untimed first"),
            LyricLine(4000, 6000, "Timed", syllables = listOf(LyricSyllable("Timed", 4000, 6000))),
            LyricLine(6000, 9000, "Untimed middle"),
            LyricLine(9000, 11000, "Timed last", syllables = listOf(LyricSyllable("Timed last", 9000, 11000))),
        ), SyncLevel.SYLLABLE).toSyncedLyrics(1)
        val rows = lyrics.lines.map { prepared(it as KaraokeLine) }
        val timeline = LyricsPlaybackTimeline(lyrics, PreparedLyrics(rows))
        for (time in 0..3999) {
            timeline.update(time)
            assertEquals("No early first-line release at $time", listOf(0), timeline.focus.value.allIndices)
            assertEquals(null, timeline.state.row(rows[0].rows.single()).finishAt.value)
        }
        for (time in 4000..4002) timeline.update(time)
        assertEquals(listOf(1), timeline.focus.value.allIndices)
        for (time in 4003..5600) timeline.update(time)
        assertTrue(timeline.state.row(rows[1].rows.single()).finishAt.value != null)
        assertEquals(listOf(2), timeline.focus.value.allIndices)
        for (time in 5601..8999) {
            timeline.update(time)
            assertEquals("No early middle-line release at $time", listOf(2), timeline.focus.value.allIndices)
            assertEquals(null, timeline.state.row(rows[2].rows.single()).finishAt.value)
        }
        for (time in 9000..9002) timeline.update(time)
        assertEquals(listOf(3), timeline.focus.value.allIndices)
    }

    @Test fun unchangedSelectionReusesFocusEvenWhenFinishPredictionFires() {
        val finished = mutableSetOf<Int>()
        val manager = AppleLyricsTimeManager(listOf(
            AppleTimedLine(0, 0.0, 6.0, 4.0, 6.0), AppleTimedLine(1, 5.0, 8.0),
            AppleTimedLine(2, 8.0, 10.0),
        ), finish = { finished += it })
        manager.jump(0.0)
        val initial = manager.focus()
        for (time in 1..4250) {
            manager.update(time / 1000.0, false)
            assertSame("Focus cache at $time", initial, manager.focus())
        }
        assertTrue(0 in finished)
        manager.update(4.5, false)
        val next = manager.focus()
        assertNotSame(initial, next)
        assertEquals(listOf(1), next.allIndices)
        assertEquals(-1.0, next.followGapSeconds!!, 0.0)
        for (time in 4501..7000) {
            manager.update(time / 1000.0, false)
            assertSame(next, manager.focus())
        }
        manager.jump(0.2)
        val sought = manager.focus()
        assertNotSame(next, sought)
        assertEquals(listOf(0), sought.allIndices)
        assertEquals(0.0, sought.followGapSeconds!!, 0.0)
    }

    @Test fun springDurationIsRecomputedOnlyWhenTheCandidateGapChanges() {
        val gaps = mutableListOf<Double>()
        val manager = AppleLyricsTimeManager(listOf(
            AppleTimedLine(0, 0.0, 6.0, 4.0, 6.0), AppleTimedLine(1, 5.0, 8.0),
            AppleTimedLine(2, 8.0, 10.0),
        ), animationDuration = { gap ->
            gaps += gap
            AppleLyricsTiming.settlingDuration(gap)
        })
        manager.jump(0.0)
        for (time in 1..7000) manager.update(time / 1000.0, false)
        assertEquals(listOf(-1.0, 0.0), gaps)
        manager.jump(5.5)
        manager.update(5.501, false)
        assertEquals(listOf(-1.0, 0.0), gaps)
        manager.jump(0.0)
        manager.update(0.001, false)
        assertEquals(listOf(-1.0, 0.0, -1.0), gaps)
    }

    @Test fun cachedEndOrderingPreservesOverlapAndTheLastSelectedRowOnTies() {
        for ((end, primaryEnd, stop) in listOf(Triple(8.0, 6.0, 7100), Triple(10.0, 10.0, 7300))) {
            val finished = mutableSetOf<Int>()
            val manager = AppleLyricsTimeManager(listOf(
                AppleTimedLine(0, 0.0, end, primaryEnd, end), AppleTimedLine(1, 5.0, 8.0),
                AppleTimedLine(2, 8.0, 10.0),
            ), finish = { finished += it })
            manager.jump(0.0)
            for (time in 1..stop) manager.update(time / 1000.0, true)
            assertEquals(listOf(0, 1), manager.focus().allIndices)
            assertTrue("The last row in a stable end-time sort must own the finish threshold", finished.isEmpty())
        }
    }

    @Test fun exhaustedCursorStillReleasesOverlapAndHonorsBackgroundRetention() {
        for (waiting in listOf(false, true)) {
            val finished = mutableSetOf<Int>()
            val manager = AppleLyricsTimeManager(listOf(
                AppleTimedLine(0, 0.0, 6.0, 4.0, 6.0), AppleTimedLine(1, 5.0, 8.0),
            ), finish = { finished += it })
            manager.jump(0.0)
            for (time in 1..9000) {
                manager.update(time / 1000.0, waiting)
                if (time == 5500) assertEquals(if (waiting) listOf(0, 1) else listOf(1), manager.focus().allIndices)
                if (time >= 6000) assertEquals(listOf(1), manager.focus().allIndices)
            }
            assertFalse("No terminal candidate may finish the final line", 1 in finished)
        }
    }

    @Test fun exhaustedCursorCanSeekBackAndPlayTheEndingAgain() {
        val manager = AppleLyricsTimeManager(remixEnding().mapIndexed { index, source ->
            AppleTimedLine(index, source.start / 1000.0, source.end / 1000.0)
        })
        repeat(2) {
            manager.jump(124.3)
            assertEquals(listOf(0), manager.focus().allIndices)
            for (time in 124301..129000) manager.update(time / 1000.0, false)
            assertEquals(listOf(2), manager.focus().allIndices)
        }
    }

    @Test fun earlySelectionOfTheFinalLineNeverReseedsAnEarlierCandidate() {
        for (waiting in listOf(false, true)) {
            val sources = remixEnding()
            val manager = AppleLyricsTimeManager(sources.mapIndexed { index, source ->
                AppleTimedLine(index, source.start / 1000.0, source.end / 1000.0)
            })
            manager.jump(124.3)
            var previous = manager.focus().allIndices
            val entrances = IntArray(sources.size)
            for (time in 124301..129000) {
                manager.update(time / 1000.0, waiting)
                val current = manager.focus().allIndices
                for (index in current) if (index !in previous) entrances[index]++
                previous = current
            }
            assertEquals("The final line must be selected only once", 1, entrances.last())
            assertEquals("The preceding line must not return", 1, entrances[1])
            assertEquals(listOf(2), manager.focus().allIndices)
        }
    }

    @Test fun remixFinalActionHasTheSameSweepStateDuringSequentialPlaybackAndClickSeek() {
        val sources = remixEnding()
        val prepared = sources.map { prepared(it) }
        fun timeline() = LyricsPlaybackTimeline(SyncedLyrics(sources, predictiveTiming = true), PreparedLyrics(prepared))
        val sequential = timeline()
        val clicked = timeline()
        val last = prepared.last().rows.single()
        sequential.update(124300, discontinuity = true)
        clicked.update(sources.last().start, discontinuity = true)
        for (time in 124301..129000) {
            sequential.update(time)
            if (time < sources.last().start) continue
            clicked.update(time)
            assertEquals("Final row clock at $time", clicked.state.row(last).time.intValue,
                sequential.state.row(last).time.intValue)
            assertEquals("Final row finish state at $time", clicked.state.row(last).finishAt.value,
                sequential.state.row(last).finishAt.value)
            assertEquals("Without a following line the final word must keep its own timing at $time",
                null, sequential.state.row(last).finishAt.value)
        }
    }

    private fun remixEnding() = listOf(
        line(124198, 125766).copy(syllables = listOf(
            KaraokeSyllable("Drinks, ", 124198, 125081), KaraokeSyllable("action", 125210, 125766),
        )),
        line(125454, 126178).copy(syllables = listOf(
            KaraokeSyllable("We ", 125454, 125655), KaraokeSyllable("got ", 125655, 125973),
            KaraokeSyllable("that", 125973, 126178),
        )),
        line(126178, 127802).copy(syllables = listOf(
            KaraokeSyllable("Lights, ", 126178, 126696), KaraokeSyllable("camera, ", 126696, 127195),
            KaraokeSyllable("action", 127195, 127802),
        )),
    )

    @Test fun breathingDotsFinishFadingBeforeThePredictorRemovesThem() {
        val scenarios = listOf(
            0 to listOf(line(10000, 12000), line(13000, 15000)),
            1 to listOf(line(0, 2000), line(12000, 14000), line(15000, 17000)),
        )
        for ((index, sources) in scenarios) for (waiting in listOf(false, true)) {
            val timeline = LyricsPlaybackTimeline(
                SyncedLyrics(sources, predictiveTiming = true), PreparedLyrics(List(sources.size) { null }),
            )
            val start = timeline.interludeStarts[index]
            val rawEnd = timeline.interludeEnds[index]
            val visualEnd = timeline.breathingEnd(index)
            val dots = PreparedBreathingDots(start, visualEnd, KaraokeBreathingDotsDefaults())
            val legacyDots = PreparedBreathingDots(start, rawEnd, KaraokeBreathingDotsDefaults())
            assertTrue(timeline.hasInterlude(index))
            assertEquals(sources[index].start, rawEnd)
            assertTrue(visualEnd < rawEnd)
            var wasActive = false
            var removedAt: Int? = null
            for (time in 0..rawEnd) {
                timeline.update(time, waitForBackgroundVocals = waiting)
                val focus = timeline.focus.value
                val active = if (index == 0) focus.activeIntro else focus.activeInterludeIndex == index
                if (wasActive && !active) {
                    removedAt = time
                    assertTrue("The fade must run before removal", dots.alpha(dots.elapsed(time - 100)) > 0f)
                    assertTrue("No visible alpha may be cut off", dots.alpha(dots.elapsed(time - 1)) < 0.001f)
                    assertEquals(0f, dots.alpha(dots.elapsed(time)), 0f)
                    assertEquals("The original end left dots fully visible at removal", 1f,
                        legacyDots.alpha(legacyDots.elapsed(time)), 0f)
                    break
                }
                wasActive = active
            }
            assertEquals(visualEnd + 1, removedAt)
        }
    }

    @Test fun adjustedBreathingEndPreservesGapThresholdsAndOtherSources() {
        val sources = listOf(line(7001, 8000), line(15001, 17000))
        val apple = LyricsPlaybackTimeline(
            SyncedLyrics(sources, predictiveTiming = true), PreparedLyrics(listOf(null, null)),
        )
        assertTrue(apple.hasInterlude(0))
        assertTrue(apple.hasInterlude(1))
        assertEquals(8100, apple.interludeStarts[1])
        assertEquals(7001, apple.introEnd)
        val ordinary = LyricsPlaybackTimeline(SyncedLyrics(sources), PreparedLyrics(listOf(null, null)))
        assertEquals(ordinary.introEnd, ordinary.breathingEnd(0))
        assertEquals(ordinary.interludeEnds[1], ordinary.breathingEnd(1))
    }

    @Test fun predictorMatchesLyricsXForDefaultAndBackgroundRetention() {
        for (waiting in listOf(false, true)) {
            val finished = mutableSetOf<Int>()
            val manager = AppleLyricsTimeManager(listOf(
                AppleTimedLine(0, 0.0, 6.0, 4.0, 6.0),
                AppleTimedLine(1, 5.0, 8.0),
                AppleTimedLine(2, 8.0, 10.0),
            ), finish = { finished += it })
            manager.jump(0.0)
            for (millis in 1..8500) {
                manager.update(millis / 1000.0, waiting)
                when (millis) {
                    4000 -> {
                        assertEquals(listOf(0), manager.focus().allIndices)
                        assertTrue(finished.isEmpty())
                    }
                    4250 -> {
                        assertEquals(listOf(0), manager.focus().allIndices)
                        assertEquals(setOf(0), finished)
                    }
                    4500, 5000 -> assertEquals(if (waiting) listOf(0) else listOf(1), manager.focus().allIndices)
                    5001, 5500 -> assertEquals(if (waiting) listOf(0, 1) else listOf(1), manager.focus().allIndices)
                    6000 -> assertEquals(listOf(1), manager.focus().allIndices)
                    7500 -> assertEquals(setOf(0, 1), finished)
                    7750 -> assertEquals(listOf(2), manager.focus().allIndices)
                }
            }
        }
    }

    @Test fun springSettlingDurationsMatchTheReferenceRuntime() {
        // Values evaluated by LyricsXQuartzCoreSpring with LyricsXFollowDispatch.adaptiveSpring.
        for ((gap, expected) in listOf(
            -1.0 to 0.6814139132504458, 0.0 to 0.6814139132504458,
            0.2 to 0.6814139132504458, 0.5 to 0.9366660213419491,
            0.75 to 1.180976265183868, 1.0 to 1.180976265183868,
        )) assertEquals(expected, AppleLyricsTiming.settlingDuration(gap), 1e-12)
    }

    @Test fun seekUsesTheReferenceToleranceAndResetsOverlap() {
        val manager = AppleLyricsTimeManager(listOf(
            AppleTimedLine(0, 1.0, 4.0), AppleTimedLine(1, 3.0, 6.0),
        ))
        manager.jump(0.899)
        assertTrue(manager.focus().allIndices.isEmpty())
        manager.jump(0.95)
        assertEquals(listOf(0), manager.focus().allIndices)
        manager.jump(3.2)
        assertEquals(listOf(1), manager.focus().allIndices)
        manager.jump(0.5)
        assertTrue(manager.focus().allIndices.isEmpty())
    }

    @Test fun timelineKeepsBackgroundClockAndFinishSeparateFromSelection() {
        val background = KaraokeLine.AccompanimentKaraokeLine(
            listOf(KaraokeSyllable("echo", 3000, 6000)), null, KaraokeAlignment.Start, 3000, 6000,
        )
        val sources = listOf(
            line(0, 6000).copy(primaryVocalsEnd = 4000, accompanimentLines = listOf(background)),
            line(5000, 8000), line(8000, 10000),
        )
        fun fixture(): Pair<LyricsPlaybackTimeline, List<PreparedLine>> {
            val backing = prepared(background)
            val prepared = sources.mapIndexed { index, source -> prepared(source,
                if (index == 0) listOf(backing) else emptyList()) }
            return LyricsPlaybackTimeline(SyncedLyrics(sources, predictiveTiming = true), PreparedLyrics(prepared)) to prepared
        }
        val (default, prepared) = fixture()
        val mainRow = prepared[0].rows.single()
        val backing = prepared[0].after.single()
        val bgRow = backing.rows.single()
        default.update(0)
        for (time in 1..4250) default.update(time)
        assertTrue(default.state.row(mainRow).finishAt.value != null)
        assertEquals(null, default.state.row(bgRow).finishAt.value)
        assertEquals(listOf(0), default.focus.value.allIndices)
        assertEquals(4250, default.state.row(bgRow).time.intValue)
        for (time in 4251..4500) default.update(time)
        assertEquals(listOf(1), default.focus.value.allIndices)
        assertFalse(default.state.line(backing).visible.value)
        val frozen = default.state.row(bgRow).time.intValue
        for (time in 4501..6500) default.update(time)
        assertEquals(frozen, default.state.row(bgRow).time.intValue)
        default.update(4400, discontinuity = true)
        assertEquals(null, default.state.row(mainRow).finishAt.value)
        assertEquals(4400, default.state.row(bgRow).time.intValue)

        val (waiting, waitingPrepared) = fixture()
        val nextSweep = waiting.state.row(waitingPrepared[1].rows.single())
        waiting.update(0, waitForBackgroundVocals = true)
        for (time in 1..5000) waiting.update(time, waitForBackgroundVocals = true)
        assertEquals(5000, nextSweep.time.intValue)
        assertEquals(Int.MIN_VALUE, nextSweep.drawTime(animated = true))
        waiting.update(5001, waitForBackgroundVocals = true)
        assertEquals(5001, nextSweep.sweepSelectedAt.intValue)
        assertEquals(5001, nextSweep.drawTime(animated = true))
        for (time in 5002..5500) waiting.update(time, waitForBackgroundVocals = true)
        assertEquals(listOf(0, 1), waiting.focus.value.allIndices)
        waiting.update(5500, waitForBackgroundVocals = false)
        assertEquals(listOf(1), waiting.focus.value.allIndices)
        waiting.update(4800, discontinuity = true)
        assertEquals(Int.MIN_VALUE, nextSweep.drawTime(animated = true))
    }

    @Test fun explicitShortSeekResetsWordClockWithinTheSameBoundary() {
        val source = line(0, 5000)
        val prepared = prepared(source)
        val timeline = LyricsPlaybackTimeline(SyncedLyrics(listOf(source), predictiveTiming = true), PreparedLyrics(listOf(prepared)))
        timeline.update(3000)
        timeline.update(2900)
        assertEquals(3000, timeline.state.row(prepared.rows.single()).time.intValue)
        timeline.update(2900, discontinuity = true)
        assertEquals(2900, timeline.state.row(prepared.rows.single()).time.intValue)
    }

    @Test fun instrumentalThresholdIsStrictAndUsesCombinedVocalEnd() {
        for (start in listOf(7000, 7001)) {
            val sources = listOf(line(start, start + 1000), line(start + 8001, start + 10000))
            val timeline = LyricsPlaybackTimeline(SyncedLyrics(sources, predictiveTiming = true), PreparedLyrics(listOf(null, null)))
            assertEquals(start > 7000, timeline.hasInterlude(0))
            assertTrue(timeline.hasInterlude(1))
            assertEquals(start + 1100, timeline.interludeStarts[1])
        }
    }

    private fun line(start: Int, end: Int) = KaraokeLine.MainKaraokeLine(
        listOf(KaraokeSyllable("word", start, end)), null, KaraokeAlignment.Start, start, end,
    )

    private fun prepared(source: KaraokeLine, after: List<PreparedLine> = emptyList()): PreparedLine {
        val row = PreparedRow(emptyList(), Rect.Zero, false, source.start, source.end, source.end, source.hasSyllableTiming,
            listOf(RenderWindow(source.start, source.end)), intArrayOf(), intArrayOf(), floatArrayOf(), 0f, 0f,
            0f, 40f, 0f, 1f)
        return PreparedLine(source, emptyList(), listOf(row), 100f, 40f, false, emptyList(), after, null, null)
    }
}

class LyricsRowClockTest {
    @Test fun staticDrawsDoNotObserveTheClockWhileAnimatedDrawsStillDo() {
        val row = RowPlaybackState()
        val observer = SnapshotStateObserver { it() }
        var staticInvalidations = 0
        var animatedInvalidations = 0
        Snapshot.sendApplyNotifications()
        observer.start()
        try {
            observer.observeReads(Any(), { _: Any -> staticInvalidations++ }) {
                assertEquals(Int.MAX_VALUE, row.drawTime(animated = false))
            }
            observer.observeReads(Any(), { _: Any -> animatedInvalidations++ }) {
                assertEquals(Int.MIN_VALUE, row.drawTime(animated = true))
            }
            row.time.intValue = 100
            Snapshot.sendApplyNotifications()
            assertEquals(0, staticInvalidations)
            assertEquals(1, animatedInvalidations)
            assertEquals(100, row.drawTime(animated = true))
        } finally {
            observer.stop()
            observer.clear()
        }
    }
}
