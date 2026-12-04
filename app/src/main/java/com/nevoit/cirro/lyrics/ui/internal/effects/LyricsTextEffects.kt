package com.nevoit.cirro.lyrics.ui.internal.effects

import java.lang.Character.UnicodeScript
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal class LyricsEffectSpring(stiffness: Double, damping: Double) {
    private val frequency = sqrt(stiffness)
    private val decay = damping / 2.0
    private val critical = abs(decay / frequency - 1.0) < 0.000001
    private val damped = if (critical) 0.0 else sqrt(stiffness - decay * decay)
    val duration = if (critical) {
        var time = 0.0
        while (exp(-frequency * time) * (1.0 + frequency * time) >= 0.001) time += 0.1
        time
    } else -ln(0.001 / (1.0 + abs(decay / damped))) / decay

    fun sample(seconds: Double): Double = when {
        seconds <= 0.0 -> 0.0
        seconds >= duration -> 1.0
        critical -> 1.0 - exp(-frequency * seconds) * (1.0 + frequency * seconds)
        else -> 1.0 - exp(-decay * seconds) * (cos(damped * seconds) + decay / damped * sin(damped * seconds))
    }

    companion object {
        fun response(seconds: Double): LyricsEffectSpring {
            val frequency = 2.0 * PI / seconds
            return LyricsEffectSpring(frequency * frequency, 2.0 * frequency)
        }
    }
}

internal object LyricsTextEffects {
    const val HeadstartMillis = 100
    const val LiftPoints = 2f
    const val GlowRadiusPoints = 5f
    val liftSpring = LyricsEffectSpring(14.0, 7.0)
    val resetSpring = LyricsEffectSpring.response(1.5)

    fun glowPadding(width: Float, height: Float, density: Float): Int =
        kotlin.math.ceil(
            (4f * GlowRadiusPoints + LiftPoints) * density + maxOf(width, height) * 0.14f,
        ).toInt()

    fun emphasis(durationMillis: Long, utf16Length: Int): Float =
        if (durationMillis <= 1000 || utf16Length !in 1..7) 0f
        else (durationMillis.coerceAtMost(2000) - 1000) / 1000f

    fun emphasisLanguageOverride(languageTag: String?): Boolean? =
        when (languageTag?.let { Locale.forLanguageTag(it.trim().replace('_', '-')).language }) {
            null, "", "und", "mul" -> null
            "ar", "he", "zh", "ja" -> false
            else -> true
        }

    fun supportsUntaggedEmphasis(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            when (UnicodeScript.of(codePoint)) {
                UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA,
                UnicodeScript.ARABIC, UnicodeScript.HEBREW -> return false
                else -> Unit
            }
            index += Character.charCount(codePoint)
        }
        return true
    }
}

internal class LyricsWordEffect(val seconds: Double, val count: Int, factor: Float) {
    val spring = LyricsEffectSpring.response(min(seconds, 3.0).coerceAtLeast(0.001))
    val scale = 1.0 + 0.14 * factor
    val opacity = 0.4f * factor
    val stagger = min(seconds / count.coerceAtLeast(1) * 0.4, 0.4)
    val recoveryDelay = seconds / (count.coerceAtLeast(1) * 0.5)
    val end = maxOf(seconds + LyricsTextEffects.liftSpring.duration,
        count * stagger + recoveryDelay + spring.duration)

    fun glow(elapsed: Double): Float {
        val rise = spring.sample(elapsed)
        val fall = LyricsTextEffects.liftSpring.sample(elapsed - seconds)
        return (opacity * (rise - fall)).toFloat().coerceAtLeast(0f)
    }
}

internal class LyricsGlyphPose(val width: Float, val height: Float, val baseX: Float, val baseY: Float) {
    var positionX = baseX + width * 0.5f
    var positionY = baseY + height * 0.5f
    var anchorY = 0.5f
    var scale = 1f
    val x: Float get() = positionX - width * 0.5f * scale
    val y: Float get() = positionY - height * anchorY * scale

    fun reset() {
        positionX = baseX + width * 0.5f
        positionY = baseY + height * 0.5f
        anchorY = 0.5f
        scale = 1f
    }

    fun copyFrom(other: LyricsGlyphPose) {
        positionX = other.positionX; positionY = other.positionY
        anchorY = other.anchorY; scale = other.scale
    }

    fun recover(from: LyricsGlyphPose, progress: Float) {
        positionX = from.positionX + (baseX + width * 0.5f - from.positionX) * progress
        positionY = from.positionY + (baseY + height * 0.5f - from.positionY) * progress
        anchorY = from.anchorY + (0.5f - from.anchorY) * progress
        scale = from.scale + (1f - from.scale) * progress
    }
}

internal class LyricsGlyphEffect(
    private val word: LyricsWordEffect, rank: Int, wordWidth: Float, wordHeight: Float,
    private val pose: LyricsGlyphPose, private val lift: Float,
) {
    private val delay = (rank + 1) * word.stagger
    private val targetX = (pose.baseX + ((wordWidth - wordWidth * word.scale) * 0.5 + word.scale * pose.baseX)) * 0.5
    private val targetY = (pose.baseY + (wordHeight - wordHeight * word.scale + word.scale * pose.baseY)) * 0.25 - lift

    fun sample(elapsed: Double) {
        val time = elapsed - delay
        val rise = word.spring.sample(time)
        val fall = word.spring.sample(time - word.recoveryDelay)
        val emphasis = rise - fall
        pose.positionX = (pose.baseX + pose.width * 0.5 + (targetX - pose.baseX) * emphasis).toFloat()
        pose.positionY = (pose.baseY + pose.height * 0.5 +
            (targetY - pose.baseY + pose.height * 0.5) * emphasis - lift * fall).toFloat()
        pose.anchorY = (0.5 + 0.5 * emphasis).toFloat()
        // Core Animation concatenates additive transforms. Each spring interpolates its
        // own relative scale while position, anchor and shadow use scalar addition.
        val growScale = 1.0 + (1.0 / word.scale - 1.0) * (1.0 - rise)
        val recoverScale = 1.0 + (word.scale - 1.0) * (1.0 - fall)
        pose.scale = (growScale * recoverScale).toFloat()
    }
}
