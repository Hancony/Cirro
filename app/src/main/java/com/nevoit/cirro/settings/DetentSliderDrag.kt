package com.nevoit.cirro.settings

import kotlin.math.abs

internal class DetentSliderDrag(private val lastIndex: Int, initialIndex: Int) {
    var index: Int = initialIndex.coerceIn(0, lastIndex)
        private set
    private var pointerPosition = index.toFloat()
    private var dragging = false

    val targetPosition: Float
        get() {
            if (!dragging) return index.toFloat()
            val distance = pointerPosition - index
            return index + MaxPull * distance / (PullFalloff + abs(distance))
        }

    fun begin() {
        pointerPosition = index.toFloat()
        dragging = true
    }

    fun dragBy(delta: Float) {
        if (!dragging || !delta.isFinite()) return
        // Limit endpoint overdrag so reversing a long pull cannot create a large dead zone.
        pointerPosition = (pointerPosition + delta).coerceIn(-1f, lastIndex + 1f)
        // Separate forward/reverse thresholds prevent chatter after crossing a detent.
        while (index < lastIndex && pointerPosition - index >= AdvanceThreshold) index++
        while (index > 0 && pointerPosition - index <= -AdvanceThreshold) index--
    }

    fun end() {
        select(index)
    }

    fun select(selectedIndex: Int) {
        index = selectedIndex.coerceIn(0, lastIndex)
        pointerPosition = index.toFloat()
        dragging = false
    }

    private companion object {
        const val AdvanceThreshold = 0.65f
        const val MaxPull = 0.24f
        const val PullFalloff = 0.3f
    }
}
