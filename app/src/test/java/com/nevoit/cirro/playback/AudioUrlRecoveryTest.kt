package com.nevoit.cirro.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioUrlRecoveryTest {
    @Test
    fun invalidAddressesRefreshImmediatelyButServerAndConnectionFailuresWaitForLoadRetry() {
        for (code in listOf(401, 403, 404, 410)) {
            assertEquals(AudioUrlRecovery.Immediate, audioUrlRecovery(code, 0))
        }
        for (code in listOf(500, 502, 503, 504)) {
            assertEquals(AudioUrlRecovery.NextLoad, audioUrlRecovery(code, 0))
        }
        for (reason in listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )) assertEquals(AudioUrlRecovery.NextLoad, audioUrlRecovery(null, reason))
    }

    @Test
    fun rangeContentAndCancellationErrorsDoNotSpendUrlRefreshBudget() {
        for (code in listOf(400, 416, 429)) assertEquals(AudioUrlRecovery.None, audioUrlRecovery(code, 0))
        for (reason in listOf(
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )) assertEquals(AudioUrlRecovery.None, audioUrlRecovery(null, reason))
    }

    @Test
    fun repeatedFailuresAreBoundedAndRecoverWhenTheWindowExpires() {
        val budget = AudioUrlRefreshBudget()
        assertTrue(budget.claim(0))
        assertTrue(budget.claim(1000))
        assertFalse(budget.claim(2000))
        assertFalse(budget.claim(179999))
        assertTrue(budget.claim(180000))
        assertFalse(budget.claim(180999))
        assertTrue(budget.claim(181000))
    }
}
