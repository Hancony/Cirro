package com.nevoit.cirro.playback

internal const val MvGlowSide = 96
internal const val MvGlowIntervalNanos = 1_000_000_000L / 15L

internal class MvGlowSampleSchedule {
    private var next: Long? = null

    fun due(now: Long): Boolean {
        val deadline = next
        if (deadline != null && now < deadline) return false
        next = if (deadline == null || now - deadline >= MvGlowIntervalNanos) now + MvGlowIntervalNanos
            else deadline + MvGlowIntervalNanos
        return true
    }

    fun reset() { next = null }
}

internal class MvGlowTransition {
    var previous = 0
        private set
    var current = 0
        private set
    var ready = false
        private set
    private var startedAt = 0L

    fun mix(now: Long): Float = if (!ready || previous == current) 1f else
        ((now - startedAt).toDouble() / MvGlowIntervalNanos).toFloat().coerceIn(0f, 1f)

    fun retarget(now: Long): Retarget {
        val baseline = (0..2).first { it != previous && it != current }
        val plan = Retarget(ready, previous, current, baseline, current, mix(now))
        previous = if (ready) baseline else current
        ready = true
        startedAt = now
        return plan
    }

    internal data class Retarget(
        val snapshot: Boolean,
        val from: Int,
        val to: Int,
        val baseline: Int,
        val destination: Int,
        val mix: Float,
    )
}
