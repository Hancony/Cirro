package com.nevoit.cirro.playback.sing

import java.nio.ByteBuffer

/** Owned by the separation worker together with the model's recurrent state. */
internal class FourStemFrontend : AutoCloseable {
    private var handle = nativeCreate().also { check(it != 0L) }

    fun analyze(window: ByteBuffer, spectrum: ByteBuffer) {
        check(handle != 0L)
        nativeAnalyze(handle, window, spectrum)
    }

    fun synthesize(spectrum: ByteBuffer, audio: ByteBuffer) {
        check(handle != 0L)
        nativeSynthesize(handle, spectrum, audio)
    }

    fun reset() {
        check(handle != 0L)
        nativeReset(handle)
    }

    override fun close() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeAnalyze(handle: Long, window: ByteBuffer, spectrum: ByteBuffer)
    private external fun nativeSynthesize(handle: Long, spectrum: ByteBuffer, audio: ByteBuffer)
    private external fun nativeReset(handle: Long)
    private external fun nativeDestroy(handle: Long)

    private companion object {
        init { System.loadLibrary("classic") }
    }
}
