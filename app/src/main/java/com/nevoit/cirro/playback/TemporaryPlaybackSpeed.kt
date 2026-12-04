package com.nevoit.cirro.playback

import androidx.media3.common.PlaybackParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class TemporaryPlaybackSpeed(
    private val read: () -> PlaybackParameters?,
    private val write: (PlaybackParameters) -> Unit,
    private val scope: CoroutineScope,
    private val elapsedRealtime: () -> Long,
    private val preservePitch: () -> Boolean,
    private val progressiveAcceleration: () -> Boolean,
) {
    private val owners = mutableSetOf<Any>()
    private var original: PlaybackParameters? = null
    private var applied: PlaybackParameters? = null
    private var ramp: Job? = null
    private var startedAt = 0L

    fun begin(owner: Any) {
        if (owner in owners) return
        val current = read() ?: return
        if (owners.isNotEmpty()) {
            owners += owner
            return
        }
        original = current
        owners += owner
        startedAt = elapsedRealtime()
        applied = parameters()
        write(requireNotNull(applied))
        startRamp()
    }

    fun refreshSettings() {
        val previous = applied ?: return
        if (read() != previous) return
        ramp?.cancel()
        ramp = null
        applyParameters()
        startRamp()
    }

    private fun startRamp() {
        if (!progressiveAcceleration() || elapsedRealtime() - startedAt >= RampDurationMillis) return
        ramp = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            while (isActive) {
                delay(UpdateIntervalMillis)
                if (read() != applied) break
                applyParameters()
                if (!progressiveAcceleration() || elapsedRealtime() - startedAt >= RampDurationMillis) break
            }
        }
    }

    private fun parameters(): PlaybackParameters {
        val elapsed = (elapsedRealtime() - startedAt).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / RampDurationMillis).coerceIn(0f, 1f)
        val speed = if (progressiveAcceleration()) StartSpeed + (MaxSpeed - StartSpeed) * progress else FixedSpeed
        return PlaybackParameters(speed, if (preservePitch()) 1f else speed)
    }

    private fun applyParameters() {
        val next = parameters()
        if (next == applied) return
        applied = next
        write(next)
    }

    fun end(owner: Any) {
        if (!owners.remove(owner) || owners.isNotEmpty()) return
        ramp?.cancel()
        ramp = null
        val restore = original
        val previous = applied
        original = null
        applied = null
        // A later speed change owns the current parameters; releasing this hold must not undo it.
        if (restore != null && read() == previous) write(restore)
    }

    companion object {
        private const val StartSpeed = 1f
        const val FixedSpeed = 2f
        const val MaxSpeed = 5f
        const val RampDurationMillis = 30_000L
        private const val UpdateIntervalMillis = 100L
    }
}
