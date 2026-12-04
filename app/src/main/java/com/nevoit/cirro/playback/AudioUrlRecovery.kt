package com.nevoit.cirro.playback

import androidx.media3.common.PlaybackException

internal enum class AudioUrlRecovery { None, NextLoad, Immediate }

internal fun audioUrlRecovery(responseCode: Int?, reason: Int): AudioUrlRecovery = when {
    responseCode in listOf(401, 403, 404, 410) -> AudioUrlRecovery.Immediate
    responseCode != null -> if (responseCode in 500..599) AudioUrlRecovery.NextLoad else AudioUrlRecovery.None
    reason == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        reason == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> AudioUrlRecovery.NextLoad
    else -> AudioUrlRecovery.None
}

internal class AudioUrlRefreshBudget {
    private val attempts = ArrayDeque<Long>()

    @Synchronized
    fun claim(nowMs: Long): Boolean {
        while (attempts.isNotEmpty() && nowMs - attempts.first() >= WindowMs) attempts.removeFirst()
        if (attempts.size >= MaxRefreshes) return false
        attempts.addLast(nowMs)
        return true
    }

    private companion object {
        const val WindowMs = 180_000L
        const val MaxRefreshes = 2
    }
}
