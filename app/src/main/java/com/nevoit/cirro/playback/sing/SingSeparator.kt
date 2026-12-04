package com.nevoit.cirro.playback.sing

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.nio.FloatBuffer

internal interface SingEngine : AutoCloseable {
    val delayBlocks: Int get() = SingSeparator.DelayBlocks
    fun reset()
    fun process(interleaved: FloatArray): FloatArray
    override fun close() = Unit
}

internal class SingSeparator(context: Context, threads: Int) : SingEngine, AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(threads)
        options.setInterOpNumThreads(1)
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        // Spinning competes with decoding and rendering while the player is paused.
        options.addConfigEntry("session.intra_op.allow_spinning", "0")
        options.addConfigEntry("session.inter_op.allow_spinning", "0")
        context.assets.open("sing/vi-nnet.onnx").use { input ->
            environment.createSession(input.readBytes(), options)
        }
    }
    private val stateNames = session.inputNames.filter { it != "audio" }
    private val stateShapes = stateNames.map { name ->
        (session.inputInfo.getValue(name).info as TensorInfo).shape
    }
    private val states = stateShapes.map { shape ->
        FloatArray(shape.fold(1L) { size, dimension -> Math.multiplyExact(size, dimension) }.toInt())
    }
    private val planar = FloatArray(BlockFrames * 2)

    init {
        try {
            check(session.inputNames.contains("audio") && session.outputNames.contains("target_1"))
            check(stateNames.all { name -> session.outputNames.contains(name.replace("_in_state", "_out_state")) })
        } catch (error: Throwable) {
            session.close()
            throw error
        }
    }

    override fun reset() {
        states.forEach { it.fill(0f) }
    }

    override fun process(interleaved: FloatArray): FloatArray {
        for (frame in 0 until BlockFrames) {
            planar[frame] = interleaved[frame * 2]
            planar[BlockFrames + frame] = interleaved[frame * 2 + 1]
        }
        val inputs = HashMap<String, OnnxTensor>(states.size + 1)
        try {
            inputs["audio"] = OnnxTensor.createTensor(
                environment, FloatBuffer.wrap(planar), longArrayOf(1, 2, BlockFrames.toLong()),
            )
            stateNames.forEachIndexed { index, name ->
                inputs[name] = OnnxTensor.createTensor(environment, FloatBuffer.wrap(states[index]), stateShapes[index])
            }
            session.run(inputs).use { result ->
                val output = (result.get("target_1").get() as OnnxTensor).floatBuffer
                val accompaniment = FloatArray(BlockFrames * 2)
                for (frame in 0 until BlockFrames) {
                    accompaniment[frame * 2] = output.get(frame)
                    accompaniment[frame * 2 + 1] = output.get(BlockFrames + frame)
                }
                check(accompaniment.all(Float::isFinite)) { "Non-finite separation output" }
                stateNames.forEachIndexed { index, name ->
                    val tensor = result.get(name.replace("_in_state", "_out_state")).get() as OnnxTensor
                    tensor.floatBuffer.get(states[index])
                }
                return accompaniment
            }
        } finally {
            inputs.values.forEach(OnnxTensor::close)
        }
    }

    override fun close() = session.close()

    companion object {
        const val SampleRate = 44_100
        const val BlockFrames = 4096
        const val DelayBlocks = 4
    }
}
