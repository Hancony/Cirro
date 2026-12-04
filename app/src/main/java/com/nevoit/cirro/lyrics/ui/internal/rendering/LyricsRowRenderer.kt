package com.nevoit.cirro.lyrics.ui.internal.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.nevoit.cirro.lyrics.ui.internal.diagnostics.traceLyrics
import com.nevoit.cirro.lyrics.ui.internal.effects.LyricsTextEffects
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow

internal fun DrawScope.drawPreparedRow(
    row: PreparedRow,
    time: Int,
    state: RowRenderState,
    color: Color,
    paints: RowPaints,
    debug: Boolean,
    layers: PreparedRowLayers? = null,
    glows: RowGlowLayers? = null,
    phoneticProgress: Float = 1f,
    useBlurEffect: Boolean = true,
    finishAt: Int? = null,
    finishProgress: Float = 0f,
    motion: LyricsTextMotion? = null,
    sweepSelectedAt: Int = Int.MIN_VALUE,
) {
    traceLyrics("Lyrics.drawRow") {
        val canvas = drawContext.canvas
        val motionFrame = motion?.frame?.longValue ?: 0L
        val sweepTime = time.toLong() + LyricsTextEffects.HeadstartMillis
        val inactive = row.animated && sweepTime < row.start && finishAt == null
        val alpha = if (inactive) 0.2f else 1f
        val drawColor = if (inactive) color.copy(alpha = color.alpha * alpha) else color
        val phoneticColor =
            if (inactive) paints.phoneticColor.copy(alpha = paints.phoneticColor.alpha * alpha)
            else paints.phoneticColor
        val center = if (row.animated && !inactive && sweepTime < row.sweepEnd) {
            state.sweepCenter(time, finishAt, finishProgress, sweepSelectedAt)
        } else row.sweepFinalCenter
        val masked = center != row.sweepFinalCenter
        if (masked) canvas.saveLayer(row.bounds, state.layerPaint)
        try {
            for (runIndex in row.runs.indices) {
                val run = row.runs[runIndex]
                for (groupIndex in run.groups.indices) {
                    val group = run.groups[groupIndex]
                    val cachedGroup = layers?.runs?.get(runIndex)?.get(groupIndex)
                    val staticText = group.staticText
                    val wordMotion = motion?.words?.get(runIndex)?.get(groupIndex)
                    if (useBlurEffect && wordMotion != null && cachedGroup != null) {
                        glows?.words?.get(runIndex)?.get(groupIndex)?.let {
                            drawWordGlow(wordMotion, cachedGroup, it, motionFrame, alpha, paints)
                        }
                    }
                    if (
                        !debug &&
                            staticText != null &&
                            (!row.animated || wordMotion?.combined == true)
                    ) {
                        val lift = wordMotion?.uniformLift ?: 0f
                        translate(group.staticPosition.x, group.staticPosition.y + lift) {
                            if (cachedGroup?.combined != null)
                                with(cachedGroup.combined) { draw(alpha) }
                            else with(run.profile) { draw(staticText, drawColor, Shadow.None) }
                        }
                        for (unitIndex in group.phoneticIndices) {
                            val unit = group.units[unitIndex]
                            unit.phonetic?.let {
                                translate(
                                    unit.position.x + unit.phoneticPosition.x,
                                    unit.position.y + unit.phoneticPosition.y + lift,
                                ) {
                                    val cached = cachedGroup?.units?.get(unitIndex)?.phonetic
                                    drawPhonetic(
                                        cached,
                                        glows
                                            ?.phonetics
                                            ?.get(runIndex)
                                            ?.get(groupIndex)
                                            ?.get(unitIndex),
                                        it,
                                        phoneticColor,
                                        alpha,
                                        phoneticProgress,
                                        paints,
                                        useBlurEffect,
                                    )
                                }
                            }
                        }
                        continue
                    }
                    for (unitIndex in group.units.indices) {
                        val unit = group.units[unitIndex]
                        val pose = wordMotion?.poses?.get(unitIndex)
                        val x = if (pose != null) wordMotion.originX + pose.x else unit.position.x
                        val y = if (pose != null) wordMotion.originY + pose.y else unit.position.y
                        withTransform({
                            translate(x, y)
                            if (pose != null) scale(pose.scale, pose.scale, Offset.Zero)
                        }) {
                            val cached = cachedGroup?.units?.get(unitIndex)
                            if (cached != null)
                                drawUnit(
                                    cached,
                                    alpha,
                                )
                            else
                                with(run.profile) {
                                    draw(
                                        unit.text,
                                        drawColor,
                                        Shadow.None,
                                    )
                                }
                            unit.phonetic?.let {
                                translate(unit.phoneticPosition.x, unit.phoneticPosition.y) {
                                    drawPhonetic(
                                        cached?.phonetic,
                                        glows
                                            ?.phonetics
                                            ?.get(runIndex)
                                            ?.get(groupIndex)
                                            ?.get(unitIndex),
                                        it,
                                        phoneticColor,
                                        alpha,
                                        phoneticProgress,
                                        paints,
                                        useBlurEffect,
                                    )
                                }
                            }
                            if (debug)
                                drawRect(
                                    Color.Green,
                                    size = Size(unit.width, unit.text.height),
                                    style = paints.debugStroke,
                                )
                        }
                    }
                }
            }
            if (masked) {
                // A canvas translation reuses the fixed-width shader on both Android and Skia.
                translate(left = center) {
                    drawRect(
                        state.mask,
                        Offset(row.bounds.left - center, row.bounds.top),
                        row.bounds.size,
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
        } finally {
            if (masked) canvas.restore()
        }
    }
}
