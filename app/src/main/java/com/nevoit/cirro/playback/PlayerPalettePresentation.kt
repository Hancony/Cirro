package com.nevoit.cirro.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nevoit.cirro.palette.CoverSeed

internal class PlayerPalettePresentation {
    var seed by mutableStateOf<CoverSeed?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    var requestedCover by mutableStateOf<String?>(null)
        private set
    var resolvedCover by mutableStateOf<String?>(null)
        private set
    var resolvedSeed by mutableStateOf<CoverSeed?>(null)
        private set
    private var generation = 0
    private var imageMissing = false

    fun request(cover: String, cached: CoverSeed?): Int {
        generation++
        requestedCover = cover
        resolvedCover = null
        resolvedSeed = null
        imageMissing = cover.isEmpty()
        if (cached != null || imageMissing) resolve(generation, cached)
        return generation
    }

    fun resolve(request: Int, incoming: CoverSeed?) {
        if (request != generation) return
        resolvedCover = requestedCover
        resolvedSeed = incoming
        if (incoming != null || imageMissing) seed = incoming
        ready = true
    }

    fun confirmMissingImage(cover: String) {
        if (cover != requestedCover) return
        imageMissing = true
        // A failed palette request alone does not prove that the artwork is absent.
        if (resolvedCover == cover && resolvedSeed == null) {
            seed = null
            ready = true
        }
    }
}
