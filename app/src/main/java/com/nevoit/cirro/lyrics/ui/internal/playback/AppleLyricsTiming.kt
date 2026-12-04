package com.nevoit.cirro.lyrics.ui.internal.playback

import androidx.compose.animation.core.spring
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

internal object AppleLyricsTiming {
    // Keep the native prediction window independent of the visual sweep's duration.
    const val FinishPredictionMillis = 250
    const val FinishAnimationDurationMillis = 250
    const val MaxEndOffsetSeconds = 0.5
    const val MinimumInstrumentalMillis = 7000
    const val InstrumentalStartOffsetMillis = 100

    fun instrumentalVisualEndMillis(endMillis: Int): Int {
        // Instrumental.end is the next vocal's start: replacement needs both the horizon
        // and the end-offset gate, so dots must finish fading at the later of those gates.
        val advanceMillis = minOf(MaxEndOffsetSeconds, settlingDuration(0.0)) * 1000.0
        return (endMillis.toLong() - advanceMillis.toLong()).coerceAtLeast(0L).toInt()
    }

    private fun response(gap: Double) = ((gap.coerceAtMost(0.75) - 0.2) / 0.55).coerceAtLeast(0.0)
    private fun ratio(gap: Double) = (1.0 - response(gap)) * 0.12 + 0.78
    private fun frequency(gap: Double) = 2.0 * PI / (response(gap) * 0.27 + 0.48)

    fun spring(gap: Double) = spring<Float>(
        dampingRatio = ratio(gap).toFloat(),
        stiffness = (frequency(gap) * frequency(gap)).toFloat(),
    )

    // QuartzCore's underdamped settling duration uses epsilon .001 and zero initial velocity.
    fun settlingDuration(gap: Double): Double {
        val ratio = ratio(gap)
        val b = ratio / sqrt(1.0 - ratio * ratio)
        return -ln(0.001 / (1.0 + abs(b))) / (frequency(gap) * ratio)
    }
}

internal data class AppleTimedLine(
    val sourceIndex: Int,
    val start: Double,
    val end: Double,
    val primaryEnd: Double = end,
    val backgroundEnd: Double? = null,
    val instrumental: Boolean = false,
    val canPredictEnd: Boolean = true,
) {
    // Untimed rows in a mixed document have inferred ends; they cannot release before that boundary.
    val releaseTime = (if (!instrumental && canPredictEnd) minOf(end, primaryEnd) else end) -
        if (instrumental || canPredictEnd) AppleLyricsTiming.MaxEndOffsetSeconds else 0.0
}

/** Selection and finish events follow LyricsXTimeManager; word clocks remain independent. */
internal class AppleLyricsTimeManager(
    private val lines: List<AppleTimedLine>,
    private val finish: (Int) -> Unit = {},
    private val animationDuration: (Double) -> Double = AppleLyricsTiming::settlingDuration,
) {
    private val indices = lines.withIndex().associate { it.value to it.index }
    private var cachedFocus: FocusState? = null
    private var lastSelectedByEnd: AppleTimedLine? = null
    private var durationGap = Double.NaN
    private var cachedDuration = 0.0
    var selected: List<AppleTimedLine> = emptyList()
        private set(value) {
            field = value
            cachedFocus = null
            var last: AppleTimedLine? = null
            for (line in value) if (last == null || line.end >= last.end) last = line
            // A stable end-time sort chooses the last selected row when end times tie.
            lastSelectedByEnd = last
        }
    // -1 is unseeded; lines.size is exhausted. Looking up again after predictive selection of the
    // final line can resolve to its predecessor and replay the last line, resetting its word sweep.
    private var next = -1
        set(value) {
            if (field == value) return
            field = value
            cachedFocus = null
        }
    var followGap: Double = 0.0
        private set(value) {
            if (field == value) return
            field = value
            cachedFocus = null
        }

    private fun duration(gap: Double): Double {
        if (durationGap != gap) {
            cachedDuration = animationDuration(gap)
            durationGap = gap
        }
        return cachedDuration
    }

    fun lookup(time: Double): Int? {
        if (lines.isEmpty() || lines.first().start > time) return null
        var low = 0
        var high = lines.lastIndex
        while (low <= high) {
            val mid = low + (high - low) / 2
            when {
                time < lines[mid].start -> high = mid - 1
                mid < lines.lastIndex && lines[mid + 1].start < time -> low = mid + 1
                else -> return mid
            }
        }
        return null
    }

    fun jump(time: Double) {
        if (lines.isEmpty()) return
        val index = lookup(time + 0.1) ?: 0
        val line = lines[index]
        val active = line.start < time || abs(time - line.start) <= 0.1
        selected = if (active) listOf(line) else emptyList()
        next = if (active) index + 1 else index
        followGap = 0.0
    }

    fun update(time: Double, waitForBackgroundVocals: Boolean) {
        if (lines.isEmpty()) return
        if (next < 0) {
            next = if (time <= lines.first().start) 0 else lookup(time)?.let {
                if (time < lines[it].end) it else it + 1
            } ?: lines.size
        }
        val index = next
        val candidate = lines.getOrNull(index)
        if (candidate == null && selected.size < 2) return
        val gap = if (candidate == null) 0.0 else selected.lastOrNull()?.let { candidate.start - it.end } ?: 0.0
        val duration = duration(gap)
        val horizon = time + duration
        val last = lastSelectedByEnd
        val base = time + AppleLyricsTiming.FinishPredictionMillis / 1000.0
        val decision = when {
            candidate == null -> 0
            candidate.start > base + duration || last == null -> 0
            !candidate.instrumental && !last.instrumental && indices.getValue(last) < index && candidate.start < base -> 2
            (last.instrumental || last.canPredictEnd) && last.releaseTime < base -> 1
            else -> 0
        }

        fun canDeselect(line: AppleTimedLine) =
            !waitForBackgroundVocals || line.backgroundEnd?.let { time >= it } != false
        if (decision == 1) {
            selected.forEach { if (!it.instrumental && it.canPredictEnd) finish(it.sourceIndex) }
        } else if (selected.size >= 2 && selected.first().end < horizon && canDeselect(selected.first())) {
            selected = selected.drop(1)
        }
        if (candidate == null || candidate.start > horizon) return
        if (last == null) {
            replace(index, null)
        } else if (!candidate.instrumental && !last.instrumental && indices.getValue(last) < index && candidate.start < time) {
            selected = selected + candidate
            next = index + 1
        } else if (selected.all(::canDeselect) && last.releaseTime < time) {
            replace(index, candidate.start - last.end)
        }
    }

    private fun replace(index: Int, gap: Double?) {
        selected = listOf(lines[index])
        next = index + 1
        followGap = gap ?: 0.0
    }

    fun focus(): FocusState {
        cachedFocus?.let { return it }
        val vocals = selected.filterNot { it.instrumental }.map { it.sourceIndex }
        val instrumental = selected.lastOrNull { it.instrumental }
        val first = vocals.firstOrNull() ?: instrumental?.sourceIndex
        ?: lines.getOrNull(next)?.sourceIndex ?: lines.lastOrNull()?.sourceIndex ?: 0
        return FocusState(
            first, vocals,
            instrumental?.sourceIndex?.takeIf { it > 0 },
            instrumental?.sourceIndex == 0,
            followGapSeconds = followGap,
        ).also { cachedFocus = it }
    }
}
