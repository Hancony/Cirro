package com.nevoit.cirro.lyrics.ui.internal.layout

import androidx.compose.animation.core.SpringSpec
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsScrollChain
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

internal data class LyricsLayoutChange(
    val index: Int,
    val previousHeight: Int,
    val targetHeight: Int,
    val previousVocalHeight: Int,
    val vocalHeight: Int,
    val leadingDelta: Int,
    val breathingDelta: Int,
) {
    val heightDelta: Int get() = targetHeight - previousHeight
}

/** One target-geometry snapshot, shared by prefix placement, inner content and vocal appearance. */
internal class LyricsLayoutTransition(
    val changes: List<LyricsLayoutChange>,
    val anchorIndex: Int,
    val firstVisibleIndex: Int,
    spring: SpringSpec<Float>?,
    val followIndex: Int = anchorIndex,
) {
    val stiffness = spring?.stiffness ?: DefaultSpring.stiffness
    val damping = spring?.let { 2f * it.dampingRatio * sqrt(it.stiffness) } ?: DefaultSpring.damping
    val stagger = spring != null
    val anchorDelta = changes.sumOf { if (it.index < anchorIndex) it.heightDelta else 0 }

    companion object {
        val DefaultSpring = LyricsScrollChain.of(600f, 0.1f)
        const val LineDelaySeconds = 0.05f
    }
}

internal object LyricsVocalMotion {
    const val EnterStiffness = 30f
    const val EnterDamping = 9f
    private val exitFrequency = (2.0 * PI / 0.2).toFloat()
    val ExitStiffness = exitFrequency * exitFrequency
    val ExitDamping = 2f * exitFrequency

    fun scale(progress: Float) = 0.9f + 0.1f * progress
    fun alpha(progress: Float) = progress.coerceIn(0f, 1f)
}

/** Closed-form QuartzCore spring step; coefficients are reused across all active vocal owners. */
internal class LyricsVocalSpring(stiffness: Float, damping: Float) {
    private val stiffness = stiffness.toDouble()
    private val decay = damping / 2.0
    private val frequency = sqrt(this.stiffness)
    private val critical = abs(decay / frequency - 1.0) < 0.000001
    private val dampedFrequency = if (critical) 0.0 else sqrt(this.stiffness - decay * decay)
    val duration: Double = if (!critical) {
        -ln(0.001 / (1.0 + abs(decay / dampedFrequency))) / decay
    } else {
        // QuartzCore checks critical springs at .1-second intervals, rather than a numerical root.
        var time = 0.0
        while (exp(-frequency * time) * (1.0 + frequency * time) >= 0.001) time += 0.1
        time
    }
    private var xx = 1.0
    private var xv = 0.0
    private var vx = 0.0
    private var vv = 1.0

    fun prepare(seconds: Float) {
        val time = seconds.toDouble()
        val rate = if (critical) frequency else decay
        val envelope = exp(-rate * time)
        val c = if (critical) 1.0 else cos(dampedFrequency * time)
        val s = if (critical) time else sin(dampedFrequency * time) / dampedFrequency
        xx = envelope * (c + rate * s)
        xv = envelope * s
        vx = -stiffness * xv
        vv = envelope * (c - rate * s)
    }

    fun displacement(value: Float, velocity: Float): Float = (xx * value + xv * velocity).toFloat()

    fun velocity(value: Float, velocity: Float): Float = (vx * value + vv * velocity).toFloat()
}
