package com.nevoit.cirro.playback

import androidx.media3.common.PlaybackParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryPlaybackSpeedTest {
    @Test
    fun holdRampsFromOneToFiveTimesInThirtySecondsWithoutChangingPitch() = runBlocking {
        var now = 0L
        val original = PlaybackParameters(1.25f, 0.95f)
        val parameters = MutableStateFlow(original)
        val speed = TemporaryPlaybackSpeed({ parameters.value }, { parameters.value = it }, this, { now }, { true }, { true })
        val owner = Any()
        speed.begin(owner)
        val ramp = coroutineContext.job.children.single()
        assertEquals(PlaybackParameters(1f, 1f), parameters.value)
        now = 15_000L
        withTimeout(5_000L) { parameters.first { it.speed == 3f } }
        assertEquals(1f, parameters.value.pitch, 0f)
        now = 30_000L
        withTimeout(5_000L) { parameters.first { it.speed == 5f } }
        assertEquals(1f, parameters.value.pitch, 0f)
        withTimeout(5_000L) { ramp.join() }
        now = 60_000L
        assertEquals(5f, parameters.value.speed, 0f)
        speed.end(owner)
        assertEquals(original, parameters.value)
    }

    @Test
    fun repeatedAndOverlappingHoldsDoNotRestartTheRampOrRestoreTooEarly() = runBlocking {
        var now = 0L
        val parameters = MutableStateFlow(PlaybackParameters.DEFAULT)
        val speed = TemporaryPlaybackSpeed({ parameters.value }, { parameters.value = it }, this, { now }, { true }, { true })
        val first = Any()
        val second = Any()
        speed.begin(first)
        now = 15_000L
        withTimeout(5_000L) { parameters.first { it.speed == 3f } }
        speed.begin(first)
        speed.begin(second)
        speed.end(first)
        assertEquals(3f, parameters.value.speed, 0f)
        now = 22_500L
        withTimeout(5_000L) { parameters.first { it.speed == 4f } }
        speed.end(second)
        speed.end(first)
        assertEquals(PlaybackParameters.DEFAULT, parameters.value)
        assertTrue(coroutineContext.job.children.none { it.isActive })
    }

    @Test
    fun releasingEarlyCancelsTheRampAndTheNextHoldStartsFromOne() = runBlocking {
        var now = 0L
        val parameters = MutableStateFlow(PlaybackParameters.DEFAULT)
        val speed = TemporaryPlaybackSpeed({ parameters.value }, { parameters.value = it }, this, { now }, { true }, { true })
        val owner = Any()
        speed.begin(owner)
        now = 7_500L
        withTimeout(5_000L) { parameters.first { it.speed == 2f } }
        speed.end(owner)
        assertEquals(PlaybackParameters.DEFAULT, parameters.value)
        assertTrue(coroutineContext.job.children.none { it.isActive })
        now = 30_000L
        speed.begin(owner)
        assertEquals(1f, parameters.value.speed, 0f)
        now = 45_000L
        withTimeout(5_000L) { parameters.first { it.speed == 3f } }
        speed.end(owner)
        assertEquals(PlaybackParameters.DEFAULT, parameters.value)
    }

    @Test
    fun rampAndReleaseDoNotOverwriteALaterExternalSpeedChange() = runBlocking {
        var now = 0L
        var parameters = PlaybackParameters.DEFAULT
        val speed = TemporaryPlaybackSpeed({ parameters }, { parameters = it }, this, { now }, { true }, { true })
        val owner = Any()
        speed.begin(owner)
        val ramp = coroutineContext.job.children.single()
        parameters = PlaybackParameters(1.5f, 1f)
        now = 15_000L
        withTimeout(5_000L) { ramp.join() }
        assertEquals(1.5f, parameters.speed, 0f)
        speed.end(owner)
        assertEquals(1.5f, parameters.speed, 0f)
    }

    @Test
    fun unavailableCommandsDoNotKeepAnOwnerOrWriteAfterDisconnection() = runBlocking {
        var available = false
        var writes = 0
        var parameters = PlaybackParameters.DEFAULT
        val speed = TemporaryPlaybackSpeed(
            { parameters.takeIf { available } },
            { parameters = it; writes++ },
            this,
            { 0L },
            { true },
            { true },
        )
        val owner = Any()
        speed.begin(owner)
        assertEquals(0, writes)
        available = true
        speed.begin(owner)
        assertEquals(1, writes)
        available = false
        val ramp = coroutineContext.job.children.single()
        withTimeout(5_000L) { ramp.join() }
        speed.end(owner)
        assertEquals(1, writes)
        available = true
        speed.begin(owner)
        speed.end(owner)
        assertEquals(PlaybackParameters.DEFAULT, parameters)
    }

    @Test
    fun disablingPitchPreservationMakesPitchFollowTheRampingSpeed() = runBlocking {
        var now = 0L
        val original = PlaybackParameters(1.25f, 0.95f)
        val parameters = MutableStateFlow(original)
        val speed = TemporaryPlaybackSpeed({ parameters.value }, { parameters.value = it }, this, { now }, { false }, { true })
        val owner = Any()
        speed.begin(owner)
        now = 15_000L
        withTimeout(5_000L) { parameters.first { it.speed == 3f } }
        assertEquals(3f, parameters.value.pitch, 0f)
        now = 30_000L
        withTimeout(5_000L) { parameters.first { it.speed == 5f } }
        assertEquals(5f, parameters.value.pitch, 0f)
        speed.end(owner)
        assertEquals(original, parameters.value)
    }

    @Test
    fun disablingProgressiveAccelerationUsesFixedTwoTimesSpeedWithoutARamp() = runBlocking {
        var now = 0L
        val original = PlaybackParameters(1.25f, 0.95f)
        var parameters = original
        val speed = TemporaryPlaybackSpeed({ parameters }, { parameters = it }, this, { now }, { false }, { false })
        val owner = Any()
        speed.begin(owner)
        assertEquals(PlaybackParameters(2f, 2f), parameters)
        assertTrue(coroutineContext.job.children.none { it.isActive })
        now = 15_000L
        speed.refreshSettings()
        assertEquals(PlaybackParameters(2f, 2f), parameters)
        speed.end(owner)
        assertEquals(original, parameters)
    }

    @Test
    fun changingEitherSettingDuringAHoldUpdatesImmediatelyWithoutRestartingElapsedTime() = runBlocking {
        var now = 0L
        var preservePitch = true
        var progressive = true
        val original = PlaybackParameters.DEFAULT
        val parameters = MutableStateFlow(original)
        val speed = TemporaryPlaybackSpeed(
            { parameters.value }, { parameters.value = it }, this, { now }, { preservePitch }, { progressive },
        )
        val owner = Any()
        speed.begin(owner)
        now = 15_000L
        withTimeout(5_000L) { parameters.first { it.speed == 3f } }
        preservePitch = false
        speed.refreshSettings()
        assertEquals(PlaybackParameters(3f, 3f), parameters.value)
        progressive = false
        speed.refreshSettings()
        assertEquals(PlaybackParameters(2f, 2f), parameters.value)
        assertTrue(coroutineContext.job.children.none { it.isActive })
        now = 22_500L
        progressive = true
        speed.refreshSettings()
        assertEquals(PlaybackParameters(4f, 4f), parameters.value)
        val ramp = coroutineContext.job.children.single { it.isActive }
        now = 30_000L
        withTimeout(5_000L) { parameters.first { it.speed == 5f } }
        withTimeout(5_000L) { ramp.join() }
        preservePitch = true
        speed.refreshSettings()
        assertEquals(PlaybackParameters(5f, 1f), parameters.value)
        speed.end(owner)
        assertEquals(original, parameters.value)
    }
}
