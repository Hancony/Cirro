package com.nevoit.cirro.playback.sing

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

internal class FourStemSeparator(context: Context, threads: Int) : SingEngine {
    override val delayBlocks: Int = 2
    private val environment = OrtEnvironment.getEnvironment()
    private val tensors = mutableListOf<OnnxTensor>()
    private val inputs = linkedMapOf<String, OnnxTensor>()
    private val outputs = linkedMapOf<String, OnnxTensor>()
    private val states = mutableListOf<Pair<FloatBuffer, FloatBuffer>>()
    private val session: OrtSession
    private val frontend: FourStemFrontend
    private val window = directFloats((BlockFrames + LookaheadFrames) * 2)
    private val spectrumIn = directFloats(Frames * 4 * Bins)
    private val spectrumOut = directFloats(Frames * 16 * Bins)
    private val audioOut = directFloats(BlockFrames * 2)
    private val windowFloats = window.asFloatBuffer()
    private val audioFloats = audioOut.asFloatBuffer()
    private val previous = FloatArray(BlockFrames * 2)
    private var primed = false

    init {
        val loaded = OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(threads)
            options.setInterOpNumThreads(1)
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            options.addConfigEntry("session.intra_op.allow_spinning", "0")
            options.addConfigEntry("session.inter_op.allow_spinning", "0")
            context.assets.open("sing/mss-model.onnx").use { input ->
                environment.createSession(input.readBytes(), options)
            }
        }
        var native: FourStemFrontend? = null
        try {
            check(loaded.inputNames.size == 29 && loaded.outputNames.size == 29)
            fun shape(name: String, input: Boolean): LongArray =
                ((if (input) loaded.inputInfo else loaded.outputInfo).getValue(name).info as TensorInfo).shape
            val inputShape = longArrayOf(1, Frames.toLong(), 4, Bins.toLong())
            val outputShape = longArrayOf(1, Frames.toLong(), 16, Bins.toLong())
            check(shape("input_1", true).contentEquals(inputShape))
            check(shape("Identity", false).contentEquals(outputShape))
            inputs["input_1"] = tensor(spectrumIn.asFloatBuffer(), inputShape)
            outputs["Identity"] = tensor(spectrumOut.asFloatBuffer(), outputShape)
            repeat(28) { index ->
                val inputName = "input_${index + 2}"
                val outputName = "Identity_${index + 1}"
                val stateShape = shape(inputName, true)
                check(stateShape.contentEquals(shape(outputName, false)))
                val count = stateShape.fold(1L, Math::multiplyExact).toInt()
                val input = directFloats(count).asFloatBuffer()
                val output = directFloats(count).asFloatBuffer()
                states += input to output
                inputs[inputName] = tensor(input, stateShape)
                outputs[outputName] = tensor(output, stateShape)
            }
            native = FourStemFrontend()
            session = loaded
            frontend = native
            reset()
        } catch (error: Throwable) {
            native?.close()
            tensors.forEach { runCatching { it.close() } }
            loaded.close()
            throw error
        }
    }

    override fun reset() {
        primed = false
        previous.fill(0f)
        states.forEach { (input, _) ->
            input.clear()
            while (input.hasRemaining()) input.put(0f)
            input.clear()
        }
        frontend.reset()
    }

    override fun process(interleaved: FloatArray): FloatArray {
        require(interleaved.size == BlockFrames * 2)
        if (!primed) {
            interleaved.copyInto(previous)
            primed = true
            return FloatArray(BlockFrames * 2)
        }
        // One block supplies analysis lookahead; another lets synthesis include the
        // next spectral group's overlapping frames. SingStream trims both priming
        // outputs and supplies the same number of zero blocks to drain the real tail.
        windowFloats.clear()
        windowFloats.put(previous)
        windowFloats.put(interleaved, 0, LookaheadFrames * 2)
        frontend.analyze(window, spectrumIn)
        // Pin output tensors to direct buffers shared with the native frontend; getFloatBuffer()
        // would allocate and copy every model output on every block.
        session.run(inputs, outputs).use { }
        states.forEach { (input, output) ->
            input.clear()
            output.clear()
            input.put(output)
            input.clear()
            output.clear()
        }
        frontend.synthesize(spectrumOut, audioOut)
        interleaved.copyInto(previous)
        audioFloats.clear()
        return FloatArray(BlockFrames * 2).also { audioFloats.get(it) }
    }

    override fun close() {
        try {
            tensors.forEach(OnnxTensor::close)
        } finally {
            try {
                session.close()
            } finally {
                frontend.close()
            }
        }
    }

    private fun tensor(buffer: FloatBuffer, shape: LongArray): OnnxTensor =
        OnnxTensor.createTensor(environment, buffer, shape).also(tensors::add)

    private companion object {
        const val Frames = 8
        const val Bins = 1024
        const val BlockFrames = SingSeparator.BlockFrames
        const val LookaheadFrames = 512

        fun directFloats(count: Int): ByteBuffer =
            ByteBuffer.allocateDirect(Math.multiplyExact(count, Float.SIZE_BYTES)).order(ByteOrder.nativeOrder())
    }
}
