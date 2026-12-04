package com.nevoit.cirro.lyrics.ui

import com.nevoit.cirro.playback.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsPositionCursorTest {
    @Test
    fun playingClockFollowsTheActualPlaybackSpeed() {
        val sample = PlaybackState(isPlaying = true, positionMs = 1_000L, sampledAtMillis = 500L, playbackSpeed = 2f)
        assertEquals(1_500, LyricsPositionCursor().advance(sample, 750L))
    }

    @Test
    fun releasingTheHoldReturnsToNormalRateWithoutResettingTheClock() {
        val cursor = LyricsPositionCursor()
        val fast = PlaybackState(isPlaying = true, positionMs = 1_000L, sampledAtMillis = 500L, playbackSpeed = 2f)
        assertEquals(1_500, cursor.advance(fast, 750L))
        val normal = fast.copy(positionMs = 1_500L, sampledAtMillis = 750L, playbackSpeed = 1f)
        assertEquals(1_750, cursor.advance(normal, 1_000L))
    }

    @Test
    fun pausedAndEndOfTrackClocksStillClampCorrectlyAtTwoTimesSpeed() {
        val paused = PlaybackState(positionMs = 1_000L, sampledAtMillis = 500L, playbackSpeed = 2f)
        assertEquals(1_000, LyricsPositionCursor().advance(paused, 900L))
        val playing = paused.copy(isPlaying = true, durationMs = 1_500L)
        assertEquals(1_500, LyricsPositionCursor().advance(playing, 1_000L))
    }

    @Test
    fun lateAndEarlyReportsCorrectWithoutFreezingOrJumpingTheFrameClock() {
        for (error in listOf(-60L, 60L)) {
            val cursor = LyricsPositionCursor()
            val playing = PlaybackState(isPlaying = true, positionMs = 1_000L, sampledAtMillis = 500L)
            cursor.advance(playing, 500L)
            assertEquals(1_500, cursor.positionAt(1_000L))
            val report = playing.copy(positionMs = 1_500L + error, sampledAtMillis = 1_000L)
            assertEquals(1_500, cursor.advance(report, 1_000L))
            val nextFrame = cursor.positionAt(1_016L)
            assertTrue(nextFrame in 1_514..1_518)
            assertEquals((2_000L + error).toInt(), cursor.positionAt(1_500L))
        }
    }

    @Test
    fun seekAndPauseStillTakeEffectImmediately() {
        val cursor = LyricsPositionCursor()
        val playing = PlaybackState(isPlaying = true, positionMs = 2_000L, sampledAtMillis = 100L)
        cursor.advance(playing, 100L)
        assertEquals(2_100, cursor.positionAt(200L))
        val seek = playing.copy(positionMs = 400L, sampledAtMillis = 200L, discontinuity = 1L)
        assertEquals(400, cursor.advance(seek, 200L))
        assertEquals(475, cursor.advance(seek.copy(isPlaying = false, positionMs = 475L), 275L))
        assertEquals(475, cursor.positionAt(1_000L))
    }
}
