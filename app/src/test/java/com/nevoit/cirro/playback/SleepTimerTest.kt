package com.nevoit.cirro.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    @Test
    fun onlyExpiresAtTheDeadlineAndOnlyOnce() {
        var now = 500L
        val timer = SleepTimer { now }
        timer.start(5)
        val deadline = requireNotNull(timer.deadline.value)
        assertEquals(300_000L, timer.remainingMillis(deadline))
        now = deadline - 1L
        assertFalse(timer.expire(deadline))
        now = deadline
        assertTrue(timer.expire(deadline))
        assertNull(timer.deadline.value)
        assertFalse(timer.expire(deadline))
    }

    @Test
    fun replacingOrCancellingPreventsTheOldDeadlineFromStoppingPlayback() {
        var now = 0L
        val timer = SleepTimer { now }
        timer.start(5)
        val oldDeadline = requireNotNull(timer.deadline.value)
        now = 60_000L
        timer.start(10)
        now = oldDeadline
        assertFalse(timer.expire(oldDeadline))
        val newDeadline = requireNotNull(timer.deadline.value)
        timer.cancel()
        now = newDeadline
        assertFalse(timer.expire(newDeadline))
        assertNull(timer.deadline.value)
    }

    @Test
    fun elapsedTimeIncludesTimeSpentAwayFromTheMenu() {
        var now = 0L
        val timer = SleepTimer { now }
        timer.start(SleepTimer.MaxMinutes)
        val deadline = requireNotNull(timer.deadline.value)
        now = deadline + 90_000L
        assertEquals(0L, timer.remainingMillis(deadline))
        assertTrue(timer.expire(deadline))
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroIsNotAnImmediateStop() {
        SleepTimer { 0L }.start(0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun cannotExceedTheRulerRange() {
        SleepTimer { 0L }.start(SleepTimer.MaxMinutes + 1)
    }
}
