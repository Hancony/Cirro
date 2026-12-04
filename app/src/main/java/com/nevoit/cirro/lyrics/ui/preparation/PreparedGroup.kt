package com.nevoit.cirro.lyrics.ui.preparation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import com.nevoit.cirro.lyrics.ui.profile.LyricsProfile
import com.nevoit.cirro.lyrics.ui.internal.effects.LyricsWordEffect

class PreparedGroup
internal constructor(
    val units: List<PreparedTextUnit>,
    accompaniment: Boolean,
    profile: LyricsProfile,
    emphasisFactor: Float,
    internal val wordLength: Int,
) {
    val sharedLayout =
        units.isNotEmpty() && units.all { it.text.layout === units.first().text.layout }
    val shapingLeft = units.minOfOrNull { it.text.left } ?: 0f
    val textWidth =
        if (sharedLayout) (units.maxOfOrNull { it.text.right } ?: 0f) - shapingLeft
        else units.sumOf { it.width.toDouble() }.toFloat()
    val width =
        maxOf(textWidth, units.maxOfOrNull { it.phonetic?.size?.width?.toFloat() ?: 0f } ?: 0f)
    private val textUnits = units.map { it.text }
    val staticText = profile.combine(textUnits)
    internal val phoneticIndices = units.indices.filter { units[it].phonetic != null }.toIntArray()
    val commonSource =
        units.isNotEmpty() && units.all { it.text.animation == units.first().text.animation }
    val effects = profile.effects(textUnits, accompaniment).let { requested ->
        if (emphasisFactor > 0f) requested else requested.copy(scale = false, glow = false)
    }
    val animationUnits =
        units
            .groupBy { it.text.animation }
            .map { (timing, drawables) ->
                PreparedAnimationUnit(timing, drawables).also { animation ->
                    drawables.forEach { it.animation = animation }
                }
            }
    var staticPosition = Offset.Zero
        internal set

    val start = units.minOfOrNull { it.text.start } ?: 0
    val end = units.maxOfOrNull { it.text.end } ?: start
    val duration = (end.toLong() - start).toFloat()
    val awesome = effects.scale || effects.glow
    internal val wordEffect = if (awesome && duration > 0f) {
        LyricsWordEffect(duration / 1000.0, units.size, emphasisFactor)
    } else null
    var pivot = Offset.Zero
        internal set
}
