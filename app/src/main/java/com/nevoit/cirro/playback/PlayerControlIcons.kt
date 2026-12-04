package com.nevoit.cirro.playback

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nevoit.material.core.animation.spring
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private object SkipTriangleMotion {
    val Distance = 6.dp
    val Outward =
        tween<Float>(durationMillis = 160, easing = CubicBezierEasing(0.35f, 0.1f, 0.45f, 1f))
    val Return = spring<Float>(durationMillis = 300, bounce = -0.1)
}

private object SkipBarMotion {
    val Distance = 6.5f.dp
    val Outward = tween<Float>(durationMillis = 200, easing = EaseInOutSine)
    val Return = spring<Float>(durationMillis = 400, bounce = 0.0)
}

private object PlayPauseMotion {
    const val HiddenScale = 0.2f

    // Measured from the outgoing fade's end; negative values overlap the two icons.
    const val GapMillis = -200L
    val Scale = spring<Float>(durationMillis = 350, bounce = 0.2)
    val Fade = tween<Float>(durationMillis = 150, easing = EaseInOutSine)
}

private class PlayPauseIconMotion(initialIsPlaying: Boolean) {
    val playScale = Animatable(if (initialIsPlaying) PlayPauseMotion.HiddenScale else 1f)
    val pauseScale = Animatable(if (initialIsPlaying) 1f else PlayPauseMotion.HiddenScale)
    val playAlpha = Animatable(if (initialIsPlaying) 0f else 1f)
    val pauseAlpha = Animatable(if (initialIsPlaying) 1f else 0f)
    private var targetIsPlaying = initialIsPlaying

    suspend fun switchTo(isPlaying: Boolean) {
        if (targetIsPlaying == isPlaying) return
        targetIsPlaying = isPlaying
        val outgoingScale = if (isPlaying) playScale else pauseScale
        val outgoingAlpha = if (isPlaying) playAlpha else pauseAlpha
        val incomingScale = if (isPlaying) pauseScale else playScale
        val incomingAlpha = if (isPlaying) pauseAlpha else playAlpha
        val fadeDurationMillis = TargetBasedAnimation(
            animationSpec = PlayPauseMotion.Fade,
            typeConverter = Float.VectorConverter,
            initialValue = outgoingAlpha.value,
            targetValue = 0f,
            initialVelocity = outgoingAlpha.velocity,
        ).durationNanos / 1_000_000L
        coroutineScope {
            launch { outgoingScale.animateTo(PlayPauseMotion.HiddenScale, PlayPauseMotion.Scale) }
            launch { outgoingAlpha.animateTo(0f, PlayPauseMotion.Fade) }
            launch {
                delay((fadeDurationMillis + PlayPauseMotion.GapMillis).coerceAtLeast(0L).milliseconds)
                launch { incomingScale.animateTo(1f, PlayPauseMotion.Scale) }
                launch { incomingAlpha.animateTo(1f, PlayPauseMotion.Fade) }
            }
        }
    }
}

internal class SkipIconMotion {
    val triangle = Animatable(0f)
    val bar = Animatable(0f)
    private var animation: Job? = null

    fun play(scope: CoroutineScope) {
        // Repeated clicks restart from the current positions instead of snapping back to rest.
        animation?.cancel()
        animation = scope.launch {
            coroutineScope {
                launch {
                    triangle.animateTo(1f, SkipTriangleMotion.Outward)
                    triangle.animateTo(0f, SkipTriangleMotion.Return)
                }
                launch {
                    bar.animateTo(1f, SkipBarMotion.Outward)
                    bar.animateTo(0f, SkipBarMotion.Return)
                }
            }
        }
    }
}

@Composable
internal fun CanvasSkipIcon(
    forward: Boolean,
    color: ColorProducer,
    motion: SkipIconMotion,
    modifier: Modifier = Modifier,
) {
    val triangle = remember { skipTrianglePath() }
    val bar = remember { skipBarPath() }
    Canvas(modifier.semantics { contentDescription = if (forward) "下一首" else "上一首" }) {
        val tint = color()
        val viewportScale = size.width / 32f
        val triangleOffset =
            motion.triangle.value * SkipTriangleMotion.Distance.toPx() / viewportScale
        val barOffset = motion.bar.value * SkipBarMotion.Distance.toPx() / viewportScale
        withTransform({
            scale(size.width / 32f, size.height / 32f, pivot = Offset.Zero)
            if (!forward) {
                translate(32f, 0f)
                scale(-1f, 1f, pivot = Offset.Zero)
            }
        }) {
            translate(left = triangleOffset) { drawPath(triangle, tint) }
            translate(left = barOffset) { drawPath(bar, tint) }
        }
    }
}

@Composable
internal fun CanvasPlayPauseIcon(
    isPlaying: Boolean,
    color: ColorProducer,
    modifier: Modifier = Modifier,
) {
    val triangle = remember { playTrianglePath() }
    val leftBar = remember { pauseLeftBarPath() }
    val rightBar = remember { pauseRightBarPath() }
    val motion = remember { PlayPauseIconMotion(isPlaying) }
    LaunchedEffect(isPlaying) { motion.switchTo(isPlaying) }
    Canvas(modifier.semantics { contentDescription = if (isPlaying) "暂停" else "播放" }) {
        val tint = color()
        val pauseAlpha = motion.pauseAlpha.value.coerceIn(0f, 1f)
        val playAlpha = motion.playAlpha.value.coerceIn(0f, 1f)
        val playScale = motion.playScale.value
        val pauseScale = motion.pauseScale.value
        withTransform({ scale(size.width / 32f, size.height / 32f, pivot = Offset.Zero) }) {
            if (playAlpha > 0f) {
                withTransform({ scale(playScale, playScale, pivot = Offset(16f, 16f)) }) {
                    drawPath(triangle, tint, alpha = playAlpha)
                }
            }
            if (pauseAlpha > 0f) {
                withTransform({ scale(pauseScale, pauseScale, pivot = Offset(16f, 16f)) }) {
                    drawPath(leftBar, tint, alpha = pauseAlpha)
                    drawPath(rightBar, tint, alpha = pauseAlpha)
                }
            }
        }
    }
}

private fun playTrianglePath() = Path().apply {
    moveTo(8.488f, 24.132f)
    lineTo(8.488f, 7.866f)
    cubicTo(8.488f, 7.28f, 8.633f, 6.851f, 8.922f, 6.577f)
    cubicTo(9.211f, 6.296f, 9.555f, 6.155f, 9.953f, 6.155f)
    cubicTo(10.305f, 6.155f, 10.664f, 6.257f, 11.031f, 6.46f)
    lineTo(24.684f, 14.441f)
    cubicTo(25.168f, 14.722f, 25.504f, 14.976f, 25.691f, 15.202f)
    cubicTo(25.887f, 15.421f, 25.984f, 15.687f, 25.984f, 15.999f)
    cubicTo(25.984f, 16.304f, 25.887f, 16.569f, 25.691f, 16.796f)
    cubicTo(25.504f, 17.022f, 25.168f, 17.276f, 24.684f, 17.558f)
    lineTo(11.031f, 25.538f)
    cubicTo(10.664f, 25.741f, 10.305f, 25.843f, 9.953f, 25.843f)
    cubicTo(9.555f, 25.843f, 9.211f, 25.702f, 8.922f, 25.421f)
    cubicTo(8.633f, 25.14f, 8.488f, 24.71f, 8.488f, 24.132f)
    close()
}

private fun skipTrianglePath() = Path().apply {
    moveTo(5.16f, 23.323f)
    lineTo(5.16f, 8.663f)
    cubicTo(5.16f, 8.116f, 5.297f, 7.71f, 5.57f, 7.444f)
    cubicTo(5.844f, 7.179f, 6.172f, 7.046f, 6.555f, 7.046f)
    cubicTo(6.898f, 7.046f, 7.238f, 7.144f, 7.574f, 7.339f)
    lineTo(19.879f, 14.511f)
    cubicTo(20.324f, 14.769f, 20.641f, 15.007f, 20.828f, 15.226f)
    cubicTo(21.016f, 15.444f, 21.109f, 15.702f, 21.109f, 15.999f)
    cubicTo(21.109f, 16.296f, 21.016f, 16.554f, 20.828f, 16.772f)
    cubicTo(20.641f, 16.991f, 20.324f, 17.229f, 19.879f, 17.487f)
    lineTo(7.574f, 24.659f)
    cubicTo(7.238f, 24.854f, 6.898f, 24.952f, 6.555f, 24.952f)
    cubicTo(6.172f, 24.952f, 5.844f, 24.819f, 5.57f, 24.554f)
    cubicTo(5.297f, 24.288f, 5.16f, 23.878f, 5.16f, 23.323f)
    close()
}

private fun skipBarPath() = Path().apply {
    moveTo(22.609f, 24.882f)
    cubicTo(22.094f, 24.882f, 21.703f, 24.749f, 21.438f, 24.483f)
    cubicTo(21.18f, 24.218f, 21.051f, 23.827f, 21.051f, 23.312f)
    lineTo(21.051f, 8.675f)
    cubicTo(21.051f, 8.159f, 21.18f, 7.769f, 21.438f, 7.503f)
    cubicTo(21.703f, 7.237f, 22.094f, 7.105f, 22.609f, 7.105f)
    lineTo(25.27f, 7.105f)
    cubicTo(25.785f, 7.105f, 26.176f, 7.233f, 26.441f, 7.491f)
    cubicTo(26.707f, 7.741f, 26.84f, 8.136f, 26.84f, 8.675f)
    lineTo(26.84f, 23.312f)
    cubicTo(26.84f, 23.827f, 26.707f, 24.218f, 26.441f, 24.483f)
    cubicTo(26.176f, 24.749f, 25.785f, 24.882f, 25.27f, 24.882f)
    close()
}

private fun pauseLeftBarPath() = Path().apply {
    moveTo(9.41f, 25.691f)
    cubicTo(8.895f, 25.691f, 8.504f, 25.558f, 8.238f, 25.292f)
    cubicTo(7.98f, 25.026f, 7.852f, 24.636f, 7.852f, 24.12f)
    lineTo(7.852f, 7.866f)
    cubicTo(7.852f, 7.351f, 7.98f, 6.964f, 8.238f, 6.706f)
    cubicTo(8.504f, 6.44f, 8.895f, 6.308f, 9.41f, 6.308f)
    lineTo(12.082f, 6.308f)
    cubicTo(12.59f, 6.308f, 12.977f, 6.433f, 13.242f, 6.683f)
    cubicTo(13.508f, 6.933f, 13.641f, 7.327f, 13.641f, 7.866f)
    lineTo(13.641f, 24.12f)
    cubicTo(13.641f, 24.636f, 13.508f, 25.026f, 13.242f, 25.292f)
    cubicTo(12.977f, 25.558f, 12.59f, 25.691f, 12.082f, 25.691f)
    close()
}

private fun pauseRightBarPath() = Path().apply {
    moveTo(19.93f, 25.691f)
    cubicTo(19.414f, 25.691f, 19.023f, 25.558f, 18.758f, 25.292f)
    cubicTo(18.492f, 25.026f, 18.359f, 24.636f, 18.359f, 24.12f)
    lineTo(18.359f, 7.866f)
    cubicTo(18.359f, 7.351f, 18.492f, 6.964f, 18.758f, 6.706f)
    cubicTo(19.023f, 6.44f, 19.414f, 6.308f, 19.93f, 6.308f)
    lineTo(22.59f, 6.308f)
    cubicTo(23.105f, 6.308f, 23.492f, 6.433f, 23.75f, 6.683f)
    cubicTo(24.016f, 6.933f, 24.148f, 7.327f, 24.148f, 7.866f)
    lineTo(24.148f, 24.12f)
    cubicTo(24.148f, 24.636f, 24.016f, 25.026f, 23.75f, 25.292f)
    cubicTo(23.492f, 25.558f, 23.105f, 25.691f, 22.59f, 25.691f)
    close()
}
