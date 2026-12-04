package com.nevoit.cirro.playback.sing

import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SingModelTest {
    @Test
    fun realModelStreamsFiniteStereoAndDrainsTheExactTrackLength() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        SingSeparator(context, threads = 4).use { model ->
            for (sampleRate in listOf(44_100, 48_000)) {
                val stream = SingStream(sampleRate, 2)
                val frames = sampleRate / 2 + 37
                var offset = 0
                while (offset < frames) {
                    val count = minOf(733, frames - offset)
                    val block = FloatArray(count * 2) { index ->
                        val frequency = if (index % 2 == 0) 440 else 659
                        (0.2 * sin(2 * PI * frequency * (offset + index / 2) / sampleRate)).toFloat()
                    }
                    stream.accept(block, model, vocalLevel = 0f)
                    offset += count
                }
                stream.finish(model, vocalLevel = 0f)
                var outputSamples = 0
                var energy = 0.0
                while (true) {
                    val output = stream.output.poll() ?: break
                    assertTrue(output.all(Float::isFinite))
                    energy += output.sumOf { (it * it).toDouble() }
                    outputSamples += output.size
                }
                assertEquals(frames * 2, outputSamples)
                assertTrue("Model unexpectedly returned only silence at $sampleRate Hz", energy > 0.001)
            }
        }
    }
}
