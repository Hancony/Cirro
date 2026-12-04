package com.nevoit.cirro.playback

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

internal class MvSeekMotion {
    val interactionSource = MutableInteractionSource()
    val elapsed = Animatable(0f)
    var generation by mutableIntStateOf(0)
        private set
    var requested by mutableStateOf(false)
        private set
    private var startedGeneration = 0

    fun replay() {
        if (requested) return
        requested = true
        generation++
    }

    suspend fun resume() {
        if (!requested) return
        val request = generation
        if (startedGeneration != request) {
            elapsed.snapTo(0f)
            startedGeneration = request
        }
        // Rotate 的源时间轴为 2 秒；按剩余进度恢复，保持之前的 2 倍速，暂停不消耗动画时间。
        val remainingMillis = (1_000 * ((2f - elapsed.value) / 2f).coerceIn(0f, 1f))
            .roundToInt().coerceAtLeast(1)
        elapsed.animateTo(2f, tween(durationMillis = remainingMillis, easing = LinearEasing))
        if (generation == request) finish()
    }

    fun finish() { requested = false }
}
