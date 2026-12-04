package com.nevoit.cirro.lyrics.ui.internal.preparation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import com.nevoit.cirro.lyrics.core.model.SyncedLyrics
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeAlignment
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeLine
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeSyllable
import com.nevoit.cirro.lyrics.core.model.synced.SyncedLine
import com.nevoit.cirro.lyrics.ui.internal.effects.LyricsTextEffects
import com.nevoit.cirro.lyrics.ui.internal.text.graphemeBoundaries
import com.nevoit.cirro.lyrics.ui.internal.text.isRtl
import com.nevoit.cirro.lyrics.ui.internal.text.resolveProfiles
import com.nevoit.cirro.lyrics.ui.preparation.MeasuredLyricsLine
import com.nevoit.cirro.lyrics.ui.preparation.PreparedGroup
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLine
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLyrics
import com.nevoit.cirro.lyrics.ui.preparation.PreparedProfileRun
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow
import com.nevoit.cirro.lyrics.ui.preparation.PreparedTextUnit
import com.nevoit.cirro.lyrics.ui.preparation.RenderWindow
import com.nevoit.cirro.lyrics.ui.profile.LyricsProfile
import com.nevoit.cirro.lyrics.ui.profile.ProfileTextUnit
import com.nevoit.cirro.lyrics.ui.profile.ProfileTiming
import kotlin.math.ceil

private class SweepSegment(
    val group: PreparedGroup,
    val syllable: KaraokeSyllable?,
    var start: Int,
    var end: Int,
    var left: Float = Float.POSITIVE_INFINITY,
    var right: Float = Float.NEGATIVE_INFINITY,
) {
    fun includeBounds(unit: ProfileTextUnit, timing: ProfileTiming, x: Float) {
        val range = timing.sourceRange
        if (range != null) {
            val text = unit.layout.layoutInput.text.text
            var first = range.min
            var end = range.max
            while (first < end && text[first].isWhitespace()) first++
            while (end > first && text[end - 1].isWhitespace()) end--
            if (first == end) return
            if (first != range.min || end != range.max) {
                for (index in first until end) {
                    val bounds = unit.layout.getBoundingBox(index)
                    left = minOf(left, x + (bounds.left - unit.left))
                    right = maxOf(right, x + (bounds.right - unit.left))
                }
                return
            }
        }
        left = minOf(left, x + timing.left)
        right = maxOf(right, x + timing.right)
    }
}

/**
 * Prepare the entire scene before publishing it. The cache also shares nested/top-level
 * accompaniment.
 */
internal fun prepareLyricsInternal(
    lyrics: SyncedLyrics,
    profiles: List<LyricsProfile>,
    measurer: TextMeasurer,
    normalStyle: TextStyle,
    accompanimentStyle: TextStyle,
    phoneticStyle: TextStyle,
    width: Float,
    density: Float,
    showPhonetic: Boolean,
    fontScale: Float = 1f,
): PreparedLyrics {
    val cache = mutableMapOf<KaraokeLine, PreparedLine>()
    val sweepWidths = mutableMapOf<TextStyle, Float>()
    val emphasisOverride = LyricsTextEffects.emphasisLanguageOverride(lyrics.language)
    val sides =
        lyrics.lines.map { line ->
            val rtl =
                when (line) {
                    is KaraokeLine -> line.syllables.joinToString("") { it.content }.isRtl()
                    is SyncedLine -> line.content.isRtl()
                    else -> false
                }
            if (line is KaraokeLine && line.alignment == KaraokeAlignment.End) !rtl else rtl
        }
    val layoutWidth = if (sides.any { it } && sides.any { !it }) width * 0.8f else width
    return PreparedLyrics(
        lyrics.lines.map { line ->
            when (line) {
                is KaraokeLine ->
                    prepareLine(
                        line,
                        profiles,
                        measurer,
                        normalStyle,
                        accompanimentStyle,
                        phoneticStyle,
                        width,
                        density,
                        showPhonetic,
                        true,
                        cache,
                        sweepWidths,
                        layoutWidth,
                        fontScale,
                        emphasisOverride,
                    )

                is SyncedLine ->
                    prepareLine(
                        KaraokeLine.MainKaraokeLine(
                            listOf(KaraokeSyllable(line.content, line.start, line.end)),
                            line.translation,
                            KaraokeAlignment.Start,
                            line.start,
                            line.end,
                        ),
                        profiles,
                        measurer,
                        normalStyle,
                        accompanimentStyle,
                        phoneticStyle,
                        width,
                        density,
                        showPhonetic,
                        false,
                        mutableMapOf(),
                        sweepWidths,
                        layoutWidth,
                        fontScale,
                    )

                else -> null
            }
        }
    )
}

/** All shaping, grouping, wrapping and geometry is completed before this value is published. */
internal fun prepareLyricsLineInternal(
    line: KaraokeLine,
    profiles: List<LyricsProfile>,
    measurer: TextMeasurer,
    normalStyle: TextStyle,
    accompanimentStyle: TextStyle,
    phoneticStyle: TextStyle,
    width: Float,
    density: Float,
    showPhonetic: Boolean,
    animate: Boolean = true,
    fontScale: Float = 1f,
): PreparedLine =
    prepareLine(
        line,
        profiles,
        measurer,
        normalStyle,
        accompanimentStyle,
        phoneticStyle,
        width,
        density,
        showPhonetic,
        animate,
        mutableMapOf(),
        mutableMapOf(),
        fontScale = fontScale,
    )

private fun prepareLine(
    line: KaraokeLine,
    profiles: List<LyricsProfile>,
    measurer: TextMeasurer,
    normalStyle: TextStyle,
    accompanimentStyle: TextStyle,
    phoneticStyle: TextStyle,
    width: Float,
    density: Float,
    showPhonetic: Boolean,
    animate: Boolean,
    cache: MutableMap<KaraokeLine, PreparedLine>,
    sweepWidths: MutableMap<TextStyle, Float>,
    layoutWidth: Float = width,
    fontScale: Float = 1f,
    emphasisOverride: Boolean? = null,
): PreparedLine {
    cache[line]?.let {
        return it
    }
    require(width.isFinite() && width > 0f) { "Prepared lyrics require a finite, positive width" }
    val animated = animate && line.hasSyllableTiming
    val accompaniment = line is KaraokeLine.AccompanimentKaraokeLine
    val style =
        (if (accompaniment) accompanimentStyle else normalStyle).copy(
            textMotion = TextMotion.Animated
        )
    val animatedPhoneticStyle = phoneticStyle.copy(textMotion = TextMotion.Animated)
    val sweepFadeWidth =
        sweepWidths.getOrPut(style) {
            val fontSize = style.fontSize
            val emPixels =
                when {
                    fontSize.isSp || fontSize.isEm ->
                        fontSize.value * density * fontScale

                    else ->
                        measurer
                            .measure("Hg", style, softWrap = false)
                            .size
                            .height
                            .toFloat()
                }
            (emPixels * 1f).takeIf { it.isFinite() && it > 0f } ?: 0.001f
        }
    val rtl = line.syllables.joinToString("") { it.content }.isRtl()
    val rightAligned = if (line.alignment == KaraokeAlignment.End) !rtl else rtl
    val measuredLine =
        MeasuredLyricsLine(
            measurer.measure(
                line.syllables.joinToString("") { it.content },
                style,
                softWrap = false,
            ),
            line.syllables,
        )
    val runs =
        resolveProfiles(line.syllables, profiles, leadingWhitespace = rightAligned).map { run ->
            PreparedProfileRun(
                run.profile,
                buildList {
                    for (source in run.groups) {
                        val first = source.indexOfFirst { it.content.isNotBlank() }
                        val last = source.indexOfLast { it.content.isNotBlank() }
                        val wordLength = when {
                            first < 0 -> 0
                            first == last -> source[first].content.trim().length
                            else -> source[first].content.trimStart().length +
                                (first + 1 until last).sumOf { source[it].content.length } +
                                source[last].content.trimEnd().length
                        }
                        val emphasis = if (animated && !accompaniment && emphasisOverride != false && first >= 0) {
                            LyricsTextEffects.emphasis(
                                source[last].end.toLong() - source[first].start,
                                wordLength,
                            )
                        } else 0f
                        val factor = if (emphasis > 0f && emphasisOverride == null &&
                            source.any { !LyricsTextEffects.supportsUntaggedEmphasis(it.content) }
                        ) 0f else emphasis
                        for (fragment in
                        run.profile.wrap(
                            run.profile.prepare(measuredLine, source, measurer, style),
                            measurer,
                            layoutWidth,
                        )) {
                            val units =
                                fragment.map { text ->
                                    PreparedTextUnit(
                                        text,
                                        if (showPhonetic)
                                            text.phonetic
                                                ?.takeIf { it.isNotBlank() }
                                                ?.let {
                                                    measurer.measure(
                                                        it,
                                                        animatedPhoneticStyle,
                                                        softWrap = true,
                                                        constraints =
                                                            Constraints(
                                                                maxWidth =
                                                                    layoutWidth
                                                                        .toInt()
                                                                        .coerceAtLeast(1)
                                                            ),
                                                    )
                                                }
                                        else null,
                                    )
                                }
                            if (units.isNotEmpty())
                                add(PreparedGroup(units, accompaniment || !animated, run.profile, factor, wordLength))
                        }
                    }
                },
            )
        }
    val rows = mutableListOf<PreparedRow>()
    var rowRuns = mutableListOf<PreparedProfileRun>()
    var rowGroups = mutableListOf<PreparedGroup>()
    var rowProfile: LyricsProfile? = null
    var rowWidth = 0f
    var top = 0f
    fun flushRun() {
        if (rowGroups.isNotEmpty()) rowRuns.add(PreparedProfileRun(rowProfile!!, rowGroups))
        rowGroups = mutableListOf()
    }

    fun flushRow() {
        flushRun()
        if (rowRuns.isEmpty()) return
        var baseline = 0f
        var descent = 0f
        var phoneticHeight = 0f
        for (run in rowRuns) for (group in run.groups) for (unit in group.units) {
            baseline = maxOf(baseline, unit.text.baseline)
            descent = maxOf(descent, unit.text.height - unit.text.baseline)
            phoneticHeight = maxOf(phoneticHeight, unit.phonetic?.size?.height?.toFloat() ?: 0f)
        }
        val left = if (rightAligned) width - rowWidth else 0f
        var x = if (rtl) left + rowWidth else left
        val segments = mutableListOf<SweepSegment>()
        var start = Int.MAX_VALUE
        var end = Int.MIN_VALUE
        var sweepEnd = Int.MIN_VALUE
        var glowLeft = Float.POSITIVE_INFINITY
        var glowRight = Float.NEGATIVE_INFINITY
        val windows = mutableListOf<RenderWindow>()
        for (run in rowRuns) for (group in run.groups) {
            // Shaping can merge glyphs or split a syllable across rows. Keep one sweep interval
            // per source syllable in this fragment, using only the geometry and times on this row.
            val groupLeft = if (rtl) x - group.width else x
            group.pivot =
                Offset(groupLeft + group.width / 2f, top + phoneticHeight + baseline + descent)
            var localX = groupLeft + (group.width - group.textWidth) / 2f
            for (unit in group.units) {
                val unitX =
                    if (group.sharedLayout)
                        groupLeft + (group.width - group.textWidth) / 2f + unit.text.left -
                                group.shapingLeft
                    else localX
                unit.position = Offset(unitX, top + phoneticHeight + baseline - unit.text.baseline)
                unit.phoneticPosition =
                    Offset(
                        (group.width - (unit.phonetic?.size?.width ?: 0)) / 2f + groupLeft - unitX,
                        -(unit.phonetic?.size?.height?.toFloat() ?: 0f),
                    )
                for (timing in unit.text.timing) {
                    if (!animated) continue
                    val existing = segments.lastOrNull()?.takeIf {
                        timing.syllable != null && it.group === group && it.syllable === timing.syllable
                    }
                    val segment = existing ?: SweepSegment(group, timing.syllable, timing.start, timing.end)
                        .also(segments::add)
                    // Keep the full timed syllable, even when a glyph slice contains only a separator.
                    segment.start = minOf(segment.start, timing.start)
                    segment.end = maxOf(segment.end, timing.end)
                    segment.includeBounds(unit.text, timing, unitX)
                }
                val motionStart = unit.text.animation.start.toLong() - LyricsTextEffects.HeadstartMillis
                val motionEnd = if (group.wordEffect != null) {
                    group.start.toLong() - LyricsTextEffects.HeadstartMillis +
                        ceil(group.wordEffect.end * 1000).toLong()
                } else motionStart + ceil(LyricsTextEffects.liftSpring.duration * 1000).toLong()
                if (animated && (group.effects.lift || group.awesome))
                    windows.add(
                        RenderWindow(
                            (if (group.awesome) group.start.toLong() - LyricsTextEffects.HeadstartMillis else motionStart)
                                .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
                            motionEnd.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
                        )
                    )
                start = minOf(start, unit.text.start)
                sweepEnd = maxOf(sweepEnd, unit.text.end)
                end =
                    maxOf(
                        end,
                        unit.text.end,
                        if (animated && (group.effects.lift || group.awesome))
                            motionEnd.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                        else Int.MIN_VALUE,
                    )
                localX += unit.width
            }
            group.staticPosition =
                Offset(
                    groupLeft + (group.width - group.textWidth) / 2f,
                    group.units.first().position.y,
                )
            if (animated && group.effects.glow) {
                val glowHeight = group.units.maxOf { it.position.y - top - phoneticHeight + it.text.height }
                val glowPadding = LyricsTextEffects.glowPadding(group.textWidth, glowHeight, density)
                glowLeft = minOf(glowLeft, group.staticPosition.x - glowPadding)
                glowRight = maxOf(glowRight, group.staticPosition.x + ceil(group.textWidth) + glowPadding)
            }
            x += if (rtl) -group.width else group.width
        }
        val sweep = segments.filter {
            it.end > it.start && it.left <= it.right && it.syllable?.content?.isBlank() != true
        }.sortedBy { it.start }
        val direction = if (rtl) -1f else 1f
        val first = sweep.firstOrNull()
        val last = sweep.lastOrNull()
        val initialCenter = if (first == null) left else
            (if (rtl) first.right else first.left) - direction * sweepFadeWidth / 2f
        val finalCenter = if (last == null) left else {
            val edge = if (rtl) minOf(last.left, glowLeft) else maxOf(last.right, glowRight)
            edge + direction * sweepFadeWidth / 2f
        }
        // Natural playback already folds the final feather into its last target. Keep the
        // native model-to-model feather delta available for a predictive finish during it.
        val lastSweepFinishDelta = if (last == null) 0f else {
            val fraction = if (last.group.wordLength in 1..2) 0.5f else 0.12f
            direction * (1f - fraction) * sweepFadeWidth
        }
        val sweepTargets = FloatArray(sweep.size) { index ->
            // The mask is removed at sweepEnd. It must already clear the last glyph and its glow.
            if (index == sweep.lastIndex) return@FloatArray finalCenter
            val segment = sweep[index]
            val next = sweep[index + 1]
            val text = segment.syllable?.content?.trim()
            val fraction = when {
                segment.group.wordLength in 1..2 -> 0.5f
                text != null &&
                    (text.length < 3 || graphemeBoundaries(text).count { it } <= 3) -> 0.25f
                else -> 0.12f
            }
            val edge = if (rtl) minOf(segment.left, next.right) else maxOf(segment.right, next.left)
            edge + direction * (fraction - 0.5f) * sweepFadeWidth
        }
        for (segment in sweep) {
            windows.add(RenderWindow(
                segment.start - LyricsTextEffects.HeadstartMillis,
                segment.end - LyricsTextEffects.HeadstartMillis,
            ))
        }
        val mergedWindows = mutableListOf<RenderWindow>()
        for (window in windows.sortedBy { it.start }) {
            val previous = mergedWindows.lastOrNull()
            if (previous != null && window.start <= previous.end)
                mergedWindows[mergedWindows.lastIndex] =
                    RenderWindow(previous.start, maxOf(previous.end, window.end))
            else mergedWindows.add(window)
        }
        val padding = maxOf(32f * density, rowWidth * 0.15f)
        rows.add(
            PreparedRow(
                rowRuns,
                Rect(
                    minOf(left - padding, glowLeft),
                    top - padding,
                    maxOf(left + rowWidth + padding, glowRight),
                    top + phoneticHeight + baseline + descent + padding,
                ),
                rtl,
                start,
                end,
                sweepEnd,
                animated,
                mergedWindows,
                IntArray(sweep.size) { sweep[it].start },
                IntArray(sweep.size) { index ->
                    val segment = sweep[index]
                    val nextStart = sweep.getOrNull(index + 1)?.start
                    // Overlapping timestamps can otherwise jump to this target on the handoff frame.
                    if (nextStart != null && nextStart > segment.start) minOf(segment.end, nextStart)
                    else segment.end
                },
                sweepTargets,
                initialCenter,
                finalCenter,
                top,
                phoneticHeight + baseline + descent,
                phoneticHeight,
                sweepFadeWidth,
                lastSweepFinishDelta = lastSweepFinishDelta,
            )
        )
        top += phoneticHeight + baseline + descent
        rowRuns = mutableListOf()
        rowWidth = 0f
    }
    for (run in runs) {
        flushRun()
        rowProfile = run.profile
        for (group in run.groups) {
            if (
                rowWidth > 0f &&
                (group.units.first().text.breakBefore || rowWidth + group.width > layoutWidth)
            )
                flushRow()
            rowGroups.add(group)
            rowWidth += group.width
        }
    }
    flushRow()
    val nested =
        (line as? KaraokeLine.MainKaraokeLine)?.accompanimentLines.orEmpty().map {
            prepareLine(
                it,
                profiles,
                measurer,
                normalStyle,
                accompanimentStyle,
                phoneticStyle,
                width,
                density,
                showPhonetic,
                animate,
                cache,
                sweepWidths,
                layoutWidth,
                fontScale,
                emphasisOverride,
            )
        }
    val mainTextStart = line.syllables.minOfOrNull { it.start } ?: line.start
    fun textStart(nestedLine: PreparedLine) =
        nestedLine.source.syllables.minOfOrNull { it.start } ?: nestedLine.source.start

    val orderedNested = nested.sortedBy { textStart(it) }
    return PreparedLine(
        line,
        runs,
        rows,
        width,
        top,
        rightAligned,
        orderedNested.filter { textStart(it) < mainTextStart },
        orderedNested.filter { textStart(it) >= mainTextStart },
        line.translation
            ?.takeIf { it.isNotBlank() }
            ?.let {
                measurer.measure(
                    it,
                    animatedPhoneticStyle.copy(
                        textAlign = if (rightAligned) TextAlign.Right else TextAlign.Left
                    ),
                    constraints = Constraints(maxWidth = layoutWidth.toInt().coerceAtLeast(1)),
                )
            },
        if (showPhonetic)
            line.phonetic
                ?.takeIf { it.isNotBlank() }
                ?.let {
                    measurer.measure(
                        it,
                        animatedPhoneticStyle.copy(
                            textAlign = if (rightAligned) TextAlign.Right else TextAlign.Left
                        ),
                        constraints =
                            Constraints(maxWidth = layoutWidth.toInt().coerceAtLeast(1)),
                    )
                }
        else null,
    )
        .also { cache[line] = it }
}
