package com.nevoit.cirro.playback.sing

import java.util.ArrayDeque
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil

internal class SingStream(private val sampleRate: Int, val channels: Int) {
    val formatError: String? = when {
        channels != 2 -> "这首歌不是双声道，暂不支持人声分离"
        sampleRate !in 8_000..192_000 -> "这首歌的采样率暂不支持人声分离"
        else -> null
    }
    val outstanding = AtomicInteger()
    val output = ConcurrentLinkedQueue<FloatArray>()
    @Volatile var discarded = false
    @Volatile var finished = false
    private val dry = ArrayDeque<FloatArray>()
    private val validModelFrames = ArrayDeque<Int>()
    private var toModel = SingResampler(sampleRate, SingSeparator.SampleRate)
    private var fromModel = SingResampler(SingSeparator.SampleRate, sampleRate)
    private var modelInput = FloatArray(0)
    private var nativeOutput = FloatArray(0)
    private var sourceFrames = 0L
    private var modelRuns = 0
    private var separating = false

    fun accept(samples: FloatArray, separator: SingEngine?, vocalLevel: Float) {
        if (separator == null || formatError != null) {
            restoreDry()
            output.add(samples)
            return
        }
        if (!separating) {
            separating = true
            separator.reset()
        }
        dry.addLast(samples)
        sourceFrames += samples.size / 2
        toModel.append(samples)
        modelInput += toModel.read()
        while (modelInput.size >= SingSeparator.BlockFrames * 2) {
            val block = modelInput.copyOfRange(0, SingSeparator.BlockFrames * 2)
            modelInput = modelInput.copyOfRange(block.size, modelInput.size)
            runBlock(separator, block, SingSeparator.BlockFrames)
        }
        emitAvailable(vocalLevel)
    }

    fun finish(separator: SingEngine?, vocalLevel: Float) {
        if (separator == null || !separating) {
            restoreDry()
            return
        }
        val totalModelFrames = ceil(sourceFrames.toDouble() * SingSeparator.SampleRate / sampleRate).toLong()
        modelInput += toModel.read(totalModelFrames)
        while (modelInput.isNotEmpty()) {
            val frames = minOf(SingSeparator.BlockFrames, modelInput.size / 2)
            val block = FloatArray(SingSeparator.BlockFrames * 2)
            modelInput.copyInto(block, endIndex = frames * 2)
            modelInput = modelInput.copyOfRange(frames * 2, modelInput.size)
            runBlock(separator, block, frames)
        }
        // Discard only the model's priming output. Feeding lookahead here recovers the final
        // real frames without inserting silence into the AudioTrack/media-position timeline.
        repeat(separator.delayBlocks) {
            runBlock(separator, FloatArray(SingSeparator.BlockFrames * 2), 0)
        }
        nativeOutput += fromModel.read(sourceFrames)
        emitAvailable(vocalLevel)
        check(dry.isEmpty()) { "Separation did not preserve the input frame count" }
        reset()
    }

    fun restoreDry() {
        while (dry.isNotEmpty()) output.add(dry.removeFirst())
        reset()
    }

    private fun runBlock(separator: SingEngine, block: FloatArray, validFrames: Int) {
        if (validFrames > 0) validModelFrames.addLast(validFrames)
        val accompaniment = separator.process(block)
        modelRuns++
        if (modelRuns <= separator.delayBlocks) return
        val count = validModelFrames.removeFirst()
        fromModel.append(accompaniment.copyOf(count * 2))
        nativeOutput += fromModel.read()
    }

    private fun emitAvailable(vocalLevel: Float) {
        while (true) {
            val original = dry.peekFirst() ?: break
            if (nativeOutput.size < original.size) break
            dry.removeFirst()
            val mixed = FloatArray(original.size) { index ->
                val accompaniment = nativeOutput[index]
                (accompaniment + vocalLevel * (original[index] - accompaniment)).coerceIn(-1f, 1f)
            }
            nativeOutput = nativeOutput.copyOfRange(original.size, nativeOutput.size)
            output.add(mixed)
        }
    }

    private fun reset() {
        toModel = SingResampler(sampleRate, SingSeparator.SampleRate)
        fromModel = SingResampler(SingSeparator.SampleRate, sampleRate)
        validModelFrames.clear()
        modelInput = FloatArray(0)
        nativeOutput = FloatArray(0)
        sourceFrames = 0L
        modelRuns = 0
        separating = false
    }
}
