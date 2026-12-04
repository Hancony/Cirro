package com.nevoit.cirro.playback

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES20
import android.os.Handler
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
internal class MvGlowRenderer(
    context: Context,
    private val bridge: MvGlowBridge,
    handler: Handler,
    onInputFrame: () -> Unit,
) : AutoCloseable {
    private val programs = mutableListOf<MvGlowProgram>()
    private val targets = mutableListOf<GlTextureInfo>()
    private var external = 0
    private var source: SurfaceTexture? = null
    private var surface: Surface? = null
    private var relay: MvGlowBridge.Input? = null
    val input: MvGlowBridge.Input get() = checkNotNull(relay)
    private val read: MvGlowProgram
    private val blur: MvGlowProgram
    private val color: MvGlowProgram
    private val composite: MvGlowProgram
    private val transition = MvGlowTransition()
    private val matrix = FloatArray(16)
    private val horizontal = floatArrayOf(1f / MvGlowSide, 0f)
    private val vertical = floatArrayOf(0f, 1f / MvGlowSide)
    var pending = false
    private var dirty = false

    init {
        try {
            fun program(name: String) = MvGlowProgram(context, name).also { programs += it }
            read = program("mv_glow_external.frag")
            blur = program("mv_glow_blur.frag")
            color = program("mv_glow_color.frag")
            composite = program("mv_glow_mix.frag")
            repeat(5) { targets += mvGlowTarget() }
            external = GlUtil.createExternalTexture()
            source = SurfaceTexture(external).apply {
                setDefaultBufferSize(MvGlowSide, MvGlowSide)
                setOnFrameAvailableListener({ onInputFrame() }, handler)
            }
            surface = Surface(checkNotNull(source))
            relay = MvGlowBridge.Input(checkNotNull(surface))
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    fun acquireInput() {
        if (!pending) return
        checkNotNull(source).updateTexImage()
        checkNotNull(source).getTransformMatrix(matrix)
        bridge.consumed(input)
        pending = false
        dirty = true
    }

    fun render(width: Int, height: Int, now: Long): Boolean {
        acquireInput()
        if (dirty) {
            dirty = false
            focus(targets[3])
            read.gl.use()
            read.gl.setSamplerTexIdUniform("uVideo", external, 0)
            read.gl.setFloatsUniform("uTexMatrix", matrix)
            read.draw()
            repeat(3) {
                blur(targets[3], targets[4], horizontal)
                blur(targets[4], targets[3], vertical)
            }
            val plan = transition.retarget(now)
            if (plan.snapshot) {
                focus(targets[plan.baseline])
                mix(plan.from, plan.to, plan.mix, MvGlowSide, MvGlowSide, background = false)
            }
            focus(targets[plan.destination])
            color.gl.use()
            color.gl.setSamplerTexIdUniform("uVideo", targets[3].texId, 0)
            color.draw()
        }
        GlUtil.focusFramebufferUsingCurrentContext(0, width, height)
        if (transition.ready) {
            mix(transition.previous, transition.current, transition.mix(now), width, height, background = true)
        } else {
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        }
        GlUtil.checkGlError()
        return transition.ready && transition.mix(now) < 1f
    }

    private fun focus(target: GlTextureInfo) =
        GlUtil.focusFramebufferUsingCurrentContext(target.fboId, MvGlowSide, MvGlowSide)

    private fun blur(from: GlTextureInfo, to: GlTextureInfo, step: FloatArray) {
        focus(to)
        blur.gl.use()
        blur.gl.setSamplerTexIdUniform("uVideo", from.texId, 0)
        blur.gl.setFloatsUniform("uStep", step)
        blur.draw()
    }

    private fun mix(from: Int, to: Int, amount: Float, width: Int, height: Int, background: Boolean) {
        composite.gl.use()
        composite.gl.setSamplerTexIdUniform("uPrevious", targets[from].texId, 0)
        composite.gl.setSamplerTexIdUniform("uCurrent", targets[to].texId, 1)
        composite.gl.setFloatUniform("uMix", amount)
        composite.gl.setFloatUniform("uBackground", if (background) 1f else 0f)
        composite.gl.setFloatsUniform("uViewport", floatArrayOf(width.toFloat(), height.toFloat()))
        composite.draw()
    }

    override fun close() {
        relay?.let(bridge::detach)
        source?.setOnFrameAvailableListener(null)
        surface?.release()
        source?.release()
        surface = null
        source = null
        targets.forEach { runCatching { it.release() } }
        programs.forEach { runCatching { it.close() } }
        targets.clear()
        programs.clear()
        if (external != 0) GlUtil.deleteTexture(external)
        external = 0
    }
}
