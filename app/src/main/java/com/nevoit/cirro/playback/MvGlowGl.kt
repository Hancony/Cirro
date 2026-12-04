package com.nevoit.cirro.playback

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
internal class MvGlowProgram(context: Context, fragment: String) : AutoCloseable {
    val gl = GlProgram(
        context.assets.open("shaders/artist_header.vert").bufferedReader().use { it.readText() },
        context.assets.open("shaders/$fragment").bufferedReader().use { it.readText() },
    ).apply { setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4) }

    fun draw() {
        gl.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun close() { gl.delete() }
}

@OptIn(UnstableApi::class)
internal fun mvGlowTarget(): GlTextureInfo {
    val texture = GlUtil.createTexture(MvGlowSide, MvGlowSide, false)
    return try {
        GlTextureInfo(texture, GlUtil.createFboForTexture(texture), -1, MvGlowSide, MvGlowSide)
    } catch (error: Exception) {
        GlUtil.deleteTexture(texture)
        throw error
    }
}
