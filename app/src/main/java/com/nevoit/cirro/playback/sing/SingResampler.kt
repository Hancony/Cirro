package com.nevoit.cirro.playback.sing

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Stateful stereo resampling; the lookahead and filter history survive decoder-buffer boundaries. */
internal class SingResampler(private val inputRate: Int, private val outputRate: Int) {
    private var data = FloatArray(0)
    private var firstFrame = 0L
    private var receivedFrames = 0L
    private var outputFrames = 0L
    private val cutoff = minOf(1.0, outputRate.toDouble() / inputRate) * 0.94

    fun append(samples: FloatArray) {
        check(samples.size % 2 == 0)
        data += samples
        receivedFrames += samples.size / 2
    }

    fun read(finalOutputFrames: Long? = null): FloatArray {
        if (inputRate == outputRate) {
            val result = data
            data = FloatArray(0)
            firstFrame = receivedFrames
            outputFrames += result.size / 2
            return result
        }
        val limit = finalOutputFrames ?: ceil(
            ((receivedFrames - Radius).coerceAtLeast(0L)) * outputRate.toDouble() / inputRate,
        ).toLong()
        val count = (limit - outputFrames).coerceAtLeast(0L).toInt()
        val result = FloatArray(count * 2)
        repeat(count) { index ->
            val position = outputFrames.toDouble() * inputRate / outputRate
            val center = floor(position).toLong()
            var left = 0.0
            var right = 0.0
            var weightSum = 0.0
            for (frame in center - Radius + 1..center + Radius) {
                val distance = position - frame
                val angle = PI * distance * cutoff
                val sinc = if (angle == 0.0) 1.0 else sin(angle) / angle
                val weight = sinc * (0.5 + 0.5 * cos(PI * distance / Radius)) * cutoff
                val local = (frame - firstFrame).toInt()
                if (local >= 0 && local < data.size / 2) {
                    left += data[local * 2] * weight
                    right += data[local * 2 + 1] * weight
                }
                weightSum += weight
            }
            result[index * 2] = (left / weightSum).toFloat()
            result[index * 2 + 1] = (right / weightSum).toFloat()
            outputFrames++
        }
        val keepFrom = (floor(outputFrames.toDouble() * inputRate / outputRate).toLong() - Radius)
            .coerceIn(firstFrame, receivedFrames)
        val discardSamples = ((keepFrom - firstFrame) * 2).toInt()
        if (discardSamples > 0) {
            data = data.copyOfRange(discardSamples, data.size)
            firstFrame = keepFrom
        }
        return result
    }
}

private const val Radius = 16
