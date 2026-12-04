package com.nevoit.cirro.data

import java.io.IOException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class SongAudioResponseTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun transportFailureStaysAnIoExceptionThroughThePlayerCauseChain() {
        val error = assertThrows(SongAudioRequestException::class.java) {
            decodeSongAudio("""{"ok":false,"errorKind":"network","retryable":true,"message":"timeout"}""", json)
        }
        assertTrue(error is IOException)
        assertTrue(error.retryable)
        assertEquals("network", error.kind)
        assertEquals(error, IOException("player", error).songAudioRequestError())
    }

    @Test
    fun apiFailurePreservesCodeAndDoesNotBecomeUnavailable() {
        for ((code, retryable) in listOf(302 to false, 400 to false, 502 to true)) {
            val error = assertThrows(SongAudioRequestException::class.java) {
                decodeSongAudio("""{"ok":false,"errorKind":"api","code":$code,"retryable":$retryable}""", json)
            }
            assertEquals(code, error.code)
            assertEquals(retryable, error.retryable)
        }
    }

    @Test
    fun malformedOrEmptySuccessNeverTriggersSongSkipping() {
        for (raw in listOf(
            "broken", "{}", """{"ok":true}""",
            """{"ok":true,"url":"file:///audio","level":"hires"}""",
            """{"ok":true,"url":"https://cdn/audio","level":"unknown"}""",
        )) {
            val error = assertThrows(SongAudioRequestException::class.java) { decodeSongAudio(raw, json) }
            assertFalse(error.retryable)
            assertEquals("response", error.kind)
        }
    }

    @Test
    fun onlyAnExplicitUnavailableResultUsesTheExistingSkipException() {
        val error = assertThrows(SongUnavailableException::class.java) {
            decodeSongAudio("""{"ok":true,"unavailable":true,"code":-110,"requestedLevel":"hires"}""", json)
        }
        assertTrue(error.message.orEmpty().contains("换一档"))
    }

    @Test
    fun successfulAudioKeepsFileIdentityAndPlaybackMetadata() {
        val audio = decodeSongAudio(
            """{"ok":true,"url":"https://cdn/audio?signature=x","level":"lossless","type":"flac","size":123,"expi":1200,"gain":1.5,"peak":0.8,"md5":"digest","extra":1}""", json,
        )
        assertEquals("digest", audio.md5)
        assertEquals(123L, audio.sizeBytes)
        assertEquals(1200L, audio.expiresInSeconds)
        assertEquals(1.5, audio.gainDb)
    }
}
