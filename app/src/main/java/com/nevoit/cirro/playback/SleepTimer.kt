package com.nevoit.cirro.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class SleepTimer(private val elapsedRealtime: () -> Long) {
    private val _deadline = MutableStateFlow<Long?>(null)
    val deadline = _deadline.asStateFlow()

    fun start(minutes: Int) {
        require(minutes in 1..MaxMinutes)
        _deadline.value = elapsedRealtime() + minutes * 60_000L
    }

    fun cancel() {
        _deadline.value = null
    }

    fun remainingMillis(deadline: Long): Long = (deadline - elapsedRealtime()).coerceAtLeast(0L)

    internal fun expire(deadline: Long): Boolean {
        if (remainingMillis(deadline) > 0L) return false
        return _deadline.compareAndSet(deadline, null)
    }

    companion object {
        const val MaxMinutes = 120
    }
}
