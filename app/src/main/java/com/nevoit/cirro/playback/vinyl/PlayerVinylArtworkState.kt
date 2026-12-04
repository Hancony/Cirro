package com.nevoit.cirro.playback.vinyl

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter

internal class PlayerVinylArtworkState {
    var painter by mutableStateOf<Painter?>(null)
        private set
    var cover by mutableStateOf<String?>(null)
        private set
    val rotation = mutableFloatStateOf(0f)
    var appearance by mutableStateOf<VinylAppearance?>(null)
    private var generation = 0
    private var requestedCover: String? = null

    fun request(cover: String): Int {
        requestedCover = cover
        return ++generation
    }

    fun publish(request: Int, cover: String, painter: Painter) {
        if (request != generation || cover != requestedCover) return
        this.cover = cover
        this.painter = painter
    }
}
