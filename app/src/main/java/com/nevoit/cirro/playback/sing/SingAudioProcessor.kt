package com.nevoit.cirro.playback.sing

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

@UnstableApi
internal class SingAudioProcessor(private val controller: SingController) : BaseAudioProcessor() {
    private var stream: SingStream? = null
    private var endQueued = false
    private var passthroughBuffer = AudioProcessor.EMPTY_BUFFER

    fun wrapSink(delegate: AudioSink): AudioSink = object : ForwardingAudioSink(delegate) {
        private var pendingBuffer: ByteBuffer? = null

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            val target = stream
            // DefaultAudioSink loops until its current decoder buffer is consumed. Applying
            // backpressure inside queueInput would spin that loop, so defer new buffers here.
            if (pendingBuffer !== buffer && target != null &&
                target.outstanding.get() >= maxOf(32_768, inputAudioFormat.sampleRate) &&
                target.output.isEmpty()
            ) return false
            pendingBuffer = buffer
            val handled = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            if (handled) pendingBuffer = null
            return handled
        }

        override fun flush() {
            pendingBuffer = null
            super.flush()
        }

        override fun reset() {
            pendingBuffer = null
            super.reset()
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> Unit
            else -> throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val target = stream ?: return
        if (endQueued || !inputBuffer.hasRemaining()) return
        if (!controller.needsProcessing && target.outstanding.get() == 0) {
            // Share the original position with downstream. Advancing it here (or using a view)
            // would let upstream reuse the PCM storage before downstream finishes reading it.
            passthroughBuffer = inputBuffer
            return
        }
        while (inputBuffer.hasRemaining()) {
            val frames = minOf(
                inputBuffer.remaining() / inputAudioFormat.bytesPerFrame,
                SingSeparator.BlockFrames,
            )
            if (frames <= 0) return
            val samples = FloatArray(frames * inputAudioFormat.channelCount) {
                when (inputAudioFormat.encoding) {
                    C.ENCODING_PCM_16BIT -> inputBuffer.short / 32768f
                    else -> inputBuffer.float.let { if (it.isFinite()) it else 0f }
                }
            }
            controller.submit(target, samples)
        }
    }

    override fun getOutput(): ByteBuffer {
        val passthrough = passthroughBuffer
        passthroughBuffer = AudioProcessor.EMPTY_BUFFER
        if (passthrough.hasRemaining()) return passthrough
        if (!hasPendingOutput()) {
            val samples = stream?.output?.poll()
            if (samples != null) {
                stream?.let { it.outstanding.addAndGet(-samples.size / it.channels) }
                val bytesPerSample = if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) 2 else 4
                val buffer = replaceOutputBuffer(samples.size * bytesPerSample)
                for (sample in samples) {
                    if (bytesPerSample == 2) buffer.putShort((sample * 32768f).toInt().coerceIn(-32768, 32767).toShort())
                    else buffer.putFloat(sample)
                }
                buffer.flip()
            }
        }
        return super.getOutput()
    }

    override fun onQueueEndOfStream() {
        if (!endQueued) {
            endQueued = true
            stream?.let(controller::endStream)
        }
    }

    override fun isEnded(): Boolean =
        super.isEnded() && !passthroughBuffer.hasRemaining() &&
            (stream?.let { it.finished && it.output.isEmpty() } ?: true)

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        endQueued = false
        passthroughBuffer = AudioProcessor.EMPTY_BUFFER
        stream = if (inputAudioFormat == AudioProcessor.AudioFormat.NOT_SET) null else
            controller.openStream(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
    }

    override fun onReset() {
        passthroughBuffer = AudioProcessor.EMPTY_BUFFER
        controller.discard(stream)
        stream = null
    }
}

