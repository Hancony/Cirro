package com.nevoit.cirro.playback

import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class MvVideoDimensions(val width: Int, val height: Int) {
    val aspectRatio: Float get() = width.toFloat() / height
}

internal class MvGlowBridge {
    var session by mutableStateOf<MvGlowSession?>(null)
    private val _videoDimensions = MutableStateFlow<MvVideoDimensions?>(null)
    val videoDimensions = _videoDimensions.asStateFlow()
    private var videoOwner: Any? = null

    @Synchronized
    fun configureVideo(owner: Any, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        videoOwner = owner
        _videoDimensions.value = MvVideoDimensions(width, height)
    }

    @Synchronized
    fun releaseVideo(owner: Any) {
        if (videoOwner !== owner) return
        videoOwner = null
        _videoDimensions.value = null
    }

    internal class Input(val surface: Surface) {
        var pending = false
    }

    private var input: Input? = null

    @Synchronized
    fun attach(input: Input) { this.input = input }

    @Synchronized
    fun detach(input: Input) {
        if (this.input === input) this.input = null
    }

    @Synchronized
    fun consumed(input: Input) { input.pending = false }

    @Synchronized
    fun submit(draw: (Input?) -> Boolean) {
        val current = input
        // One outstanding buffer keeps the producer from blocking on an inactive consumer's queue.
        if (current?.pending == true) return
        if (draw(current) && current != null) current.pending = true
    }
}
