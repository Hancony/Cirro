package com.nevoit.cirro.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenTogetherListeningTimeTest {
    @Test
    fun uses_the_official_seconds_snapshot_instead_of_time_since_joining() {
        val clock = checkNotNull(ListenTogetherListeningTime.fromJson(
            JSONObject().put("currentConnectionTime", 3_601).put("totalConnectionTime", 90_000), 10_000, true,
        ))
        assertEquals(3_606, clock.secondsAt(15_000))
        assertEquals(90_000L, clock.totalSeconds)
    }

    @Test
    fun reconnect_freezes_then_resumes_from_the_server_baseline() {
        val clock = ListenTogetherListeningTime(60, 300, 10_000, true)
        val reconnecting = clock.update(false, 16_000)
        assertEquals(66, reconnecting.secondsAt(30_000))
        assertEquals(306L, reconnecting.totalSeconds)
        val resumed = reconnecting.update(true, 30_000)
        assertEquals(68, resumed.secondsAt(32_000))
    }

    @Test
    fun missing_or_invalid_statistics_never_become_a_fabricated_zero() {
        assertNull(ListenTogetherListeningTime.fromJson(JSONObject().put("duration", 10_000), 0, true))
        assertNull(ListenTogetherListeningTime.fromJson(JSONObject().put("currentConnectionTime", -1), 0, true))
    }

    @Test
    fun duration_does_not_go_negative_or_overflow() {
        assertEquals(12, ListenTogetherListeningTime(12, null, 100, true).secondsAt(50))
        assertEquals(Long.MAX_VALUE, ListenTogetherListeningTime(Long.MAX_VALUE - 1, null, 0, true).secondsAt(100_000))
    }
}
