package com.nevoit.cirro.playback

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
internal class MvGlowSession(
    private val context: Context,
    private val bridge: MvGlowBridge,
    enabled: Boolean,
) {
    private val thread = HandlerThread("MV-Glow").apply { start() }
    private val handler = Handler(thread.looper)
    private val surfaceLock = Any()
    @Volatile private var stopped = false
    @Volatile private var enabled = enabled
    private class Output(val surface: Surface, val width: Int, val height: Int)
    private var output: Output? = null
    private var attached: Output? = null
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE
    private var placeholder: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: MvGlowRenderer? = null
    private var released = false
    private var choreographer: Choreographer? = null
    private var scheduled = false
    private val frame = Choreographer.FrameCallback { now ->
        scheduled = false
        draw(now)
    }

    init { handler.post(::initialize) }

    fun attachOutput(surface: Surface, width: Int, height: Int) {
        synchronized(surfaceLock) { output = Output(surface, width, height) }
        handler.post(::requestFrame)
    }

    fun resize(surface: Surface, width: Int, height: Int) {
        synchronized(surfaceLock) {
            val current = output
            if (current?.surface === surface && (current.width != width || current.height != height)) {
                // A new descriptor also recreates the EGL window: changing only the viewport can
                // leave its drawable at the old buffer size until another swap, absent when paused.
                output = Output(surface, width, height)
            }
        }
        handler.post(::requestFrame)
    }

    fun detachOutput(surface: Surface) {
        synchronized(surfaceLock) {
            if (output?.surface === surface) output = null
        }
        handler.post(::requestFrame)
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        handler.post {
            renderer?.let {
                if (enabled && !stopped) bridge.attach(it.input) else bridge.detach(it.input)
            }
            requestFrame()
        }
    }

    fun close() {
        // onDestroyed must not return while a worker can still submit to Compose's Surface.
        // Only surface submission is guarded; teardown runs asynchronously without a thread join.
        synchronized(surfaceLock) {
            if (stopped) return
            stopped = true
        }
        handler.post(::release)
    }

    private fun initialize() {
        if (stopped) { release(); return }
        try {
            display = GlUtil.getDefaultEglDisplay()
            eglContext = GlUtil.createEglContext(display)
            placeholder = GlUtil.createFocusedPlaceholderEglSurface(eglContext, display)
            if (stopped) { release(); return }
            choreographer = Choreographer.getInstance()
            renderer = MvGlowRenderer(context, bridge, handler) {
                renderer?.pending = true
                requestFrame()
            }
            if (stopped) { release(); return }
            if (enabled) bridge.attach(checkNotNull(renderer).input)
            requestFrame()
        } catch (error: Exception) {
            fail(error)
        }
    }

    private fun requestFrame() {
        if (stopped || scheduled || renderer == null) return
        scheduled = true
        choreographer?.postFrameCallback(frame)
    }

    private fun draw(now: Long) {
        if (stopped) return
        try {
            var animate = false
            synchronized(surfaceLock) {
                if (stopped) return@synchronized
                val target = output
                if (target !== attached) {
                    GlUtil.focusEglSurface(display, eglContext, placeholder, 1, 1)
                    if (window != EGL14.EGL_NO_SURFACE) GlUtil.destroyEglSurface(display, window)
                    window = EGL14.EGL_NO_SURFACE
                    attached = target
                    if (target != null) window = GlUtil.createEglSurface(display, target.surface, C.COLOR_TRANSFER_SDR, false)
                }
                val renderer = checkNotNull(renderer)
                if (enabled && target != null && target.width > 0 && target.height > 0) {
                    GlUtil.focusEglSurface(display, eglContext, window, target.width, target.height)
                    animate = renderer.render(target.width, target.height, now)
                    check(EGL14.eglSwapBuffers(display, window)) { "Background swap failed" }
                } else {
                    GlUtil.focusEglSurface(display, eglContext, placeholder, 1, 1)
                    renderer.acquireInput()
                }
            }
            if (animate) requestFrame()
        } catch (error: Exception) {
            fail(error)
        }
    }

    private fun fail(error: Exception) {
        stopped = true
        Log.w("MvGlow", "GPU background stopped", error)
        release()
    }

    private fun release() {
        if (released) return
        released = true
        choreographer?.removeFrameCallback(frame)
        renderer?.let { runCatching { it.close() } }
        renderer = null
        if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
        if (placeholder != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, placeholder)
        if (eglContext != EGL14.EGL_NO_CONTEXT) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(display, eglContext)
        }
        // Media3 also uses the default EGLDisplay; terminating it here would invalidate its context.
        EGL14.eglReleaseThread()
        window = EGL14.EGL_NO_SURFACE
        placeholder = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        thread.quitSafely()
    }
}
