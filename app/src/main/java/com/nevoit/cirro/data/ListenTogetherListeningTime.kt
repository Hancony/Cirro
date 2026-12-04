package com.nevoit.cirro.data

import org.json.JSONObject

/** Server currentConnectionTime/totalConnectionTime are seconds; local time only advances that snapshot. */
data class ListenTogetherListeningTime(
    val currentSeconds: Long,
    val totalSeconds: Long?,
    val sampledAtMs: Long,
    val running: Boolean,
) {
    fun secondsAt(nowMs: Long): Long {
        val delta = if (running) (nowMs - sampledAtMs).coerceAtLeast(0) / 1_000 else 0
        return currentSeconds + delta.coerceAtMost(Long.MAX_VALUE - currentSeconds)
    }

    internal fun update(connected: Boolean, nowMs: Long): ListenTogetherListeningTime {
        if (connected == running) return this
        val delta = (secondsAt(nowMs) - currentSeconds).coerceAtLeast(0)
        return copy(
            currentSeconds = secondsAt(nowMs),
            totalSeconds = totalSeconds?.let { it + delta.coerceAtMost(Long.MAX_VALUE - it) },
            sampledAtMs = nowMs,
            running = connected,
        )
    }

    internal companion object {
        fun fromJson(data: JSONObject, nowMs: Long, connected: Boolean): ListenTogetherListeningTime? {
            if (data.isNull("currentConnectionTime")) return null
            val current = data.getLong("currentConnectionTime")
            if (current < 0) return null
            val total = if (data.isNull("totalConnectionTime")) null
                else data.getLong("totalConnectionTime").takeIf { it >= 0 }
            return ListenTogetherListeningTime(current, total, nowMs, connected)
        }
    }
}
