package com.nevoit.cirro.playback

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

@OptIn(UnstableApi::class)
internal class MvGlowEffect(private val bridge: MvGlowBridge) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        MvGlowTap(context, useHdr, bridge)
}

@OptIn(UnstableApi::class)
private class MvGlowTap(context: Context, useHdr: Boolean, private val bridge: MvGlowBridge) :
    BaseGlShaderProgram(useHdr, 1) {
    private val copy = MvGlowProgram(context, "mv_glow_copy.frag")
    private val seed = runCatching { MvGlowProgram(context, "mv_glow_seed.frag") }
        .onFailure { Log.w("MvGlow", "Background shader unavailable", it) }.getOrNull()
    private val schedule = MvGlowSampleSchedule()
    private var attached: MvGlowBridge.Input? = null
    private var failed: MvGlowBridge.Input? = null
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE
    private var width = 0
    private var height = 0
    private val framebuffer = IntArray(1)

    init { seed?.gl?.setFloatUniform("uHdr", if (useHdr) 1f else 0f) }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        width = inputWidth
        height = inputHeight
        // Media3's effects path may not dispatch Player.onVideoSizeChanged. These dimensions
        // already include decoder cropping, rotation and pixel-aspect correction.
        bridge.configureVideo(this, inputWidth, inputHeight)
        val ratio = inputWidth.toFloat() / inputHeight
        val span = minOf(.6f, .6f * ratio)
        seed?.gl?.setFloatsUniform("uSpan", floatArrayOf(span, span / ratio))
        schedule.reset()
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            tap(inputTexId)
            copy.gl.use()
            copy.gl.setSamplerTexIdUniform("uVideo", inputTexId, 0)
            copy.draw()
            GlUtil.checkGlError()
        } catch (error: Exception) {
            throw VideoFrameProcessingException.from(error, presentationTimeUs)
        }
    }

    private fun tap(texture: Int) {
        val program = seed ?: return
        val display = EGL14.eglGetCurrentDisplay()
        val context = EGL14.eglGetCurrentContext()
        val drawSurface = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val readSurface = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0)
        bridge.submit { input ->
            if (input !== attached) {
                closeWindow()
                attached = input
                failed = null
                schedule.reset()
            }
            if (input == null || input === failed || !schedule.due(System.nanoTime())) return@submit false
            try {
                if (window == EGL14.EGL_NO_SURFACE) {
                    // The secondary window must use the producer context's exact EGL configuration.
                    val configId = IntArray(1)
                    check(EGL14.eglQueryContext(display, context, EGL14.EGL_CONFIG_ID, configId, 0))
                    val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
                    val count = IntArray(1)
                    check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_CONFIG_ID, configId[0], EGL14.EGL_NONE), 0, configs, 0, 1, count, 0))
                    window = EGL14.eglCreateWindowSurface(display, configs[0], input.surface, intArrayOf(EGL14.EGL_NONE), 0)
                    check(window != EGL14.EGL_NO_SURFACE) { "Background EGL window creation failed" }
                }
                check(EGL14.eglMakeCurrent(display, window, window, context))
                EGL14.eglSwapInterval(display, 0)
                GlUtil.focusFramebufferUsingCurrentContext(0, MvGlowSide, MvGlowSide)
                program.gl.use()
                program.gl.setSamplerTexIdUniform("uVideo", texture, 0)
                program.draw()
                check(EGL14.eglSwapBuffers(display, window)) { "Background EGL swap failed" }
                true
            } catch (error: Exception) {
                failed = input
                Log.w("MvGlow", "Background frame transfer failed", error)
                while (GLES20.glGetError() != GLES20.GL_NO_ERROR) { /* Drain only the failed side pass. */ }
                false
            } finally {
                // Background transfer must never change the foreground target, dimensions or context.
                check(EGL14.eglMakeCurrent(display, drawSurface, readSurface, context))
                GlUtil.focusFramebufferUsingCurrentContext(framebuffer[0], width, height)
            }
        }
    }

    private fun closeWindow() {
        if (window != EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroySurface(EGL14.eglGetCurrentDisplay(), window)
            window = EGL14.EGL_NO_SURFACE
        }
    }

    override fun flush() {
        schedule.reset()
        super.flush()
    }

    override fun release() {
        bridge.releaseVideo(this)
        var failure: Exception? = null
        for (action in listOf<() -> Unit>({ closeWindow() }, { seed?.close() }, { copy.close() }, { super.release() })) {
            try { action() } catch (error: Exception) { failure = error }
        }
        failure?.let { throw VideoFrameProcessingException.from(it) }
    }
}
