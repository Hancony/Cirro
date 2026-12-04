package com.nevoit.cirro.lyrics.ui.internal.rendering

import androidx.compose.ui.graphics.*
import com.nevoit.cirro.lyrics.ui.internal.effects.LyricsTextEffects
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow

/** Mutable draw cursor and reusable paints belong to one rendering host. */
internal class RowRenderState(private val row: PreparedRow) {
    private var sweepCursor = 0
    private var previousTime = Long.MIN_VALUE
    internal val layerPaint = Paint()
    internal val mask: Brush =
        Brush.horizontalGradient(
            if (row.rtl) listOf(Color.White.copy(alpha = 0.2f), Color.White)
            else listOf(Color.White, Color.White.copy(alpha = 0.2f)),
            startX = -row.sweepFadeWidth / 2f,
            endX = row.sweepFadeWidth / 2f,
        )

    private fun sweepIndexAt(time: Long): Int = with(row) {
        if (time < sweepStarts.first()) return -1
        if (previousTime == Long.MIN_VALUE || time < previousTime || time - previousTime > 1000L) {
            var low = 0
            var high = sweepStarts.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (sweepStarts[middle] <= time) low = middle + 1 else high = middle
            }
            sweepCursor = low - 1
        }
        while (sweepCursor < sweepStarts.lastIndex && time >= sweepStarts[sweepCursor + 1]) sweepCursor++
        previousTime = time
        return sweepCursor
    }

    internal fun sweepCenter(
        time: Int,
        finishAt: Int? = null,
        finishProgress: Float = 0f,
        selectedAt: Int = Int.MIN_VALUE,
    ): Float = with(row) {
        val now = time.toLong() + LyricsTextEffects.HeadstartMillis
        val cue = finishAt?.toLong()?.plus(LyricsTextEffects.HeadstartMillis) ?: now
        if (sweepStarts.isEmpty() || now >= sweepEnd) return sweepFinalCenter
        val i = sweepIndexAt(cue)
        if (i < 0) {
            if (finishAt == null) return sweepInitialCenter
            return if (finishProgress >= 1f) sweepFinalCenter else
                sweepInitialCenter + (sweepFinalCenter - sweepInitialCenter) * finishProgress
        }
        val start = sweepStarts[i].toLong()
        val end = sweepEnds[i].toLong()
        val selection = selectedAt.toLong() + LyricsTextEffects.HeadstartMillis
        val lateSelection = selection > start && selection < end
        // A late selection starts from the unlit edge and still reaches the scheduled boundary.
        val animationStart = if (lateSelection) selection else start
        val p = ((now - animationStart).toFloat() / (end - animationStart)).coerceIn(0f, 1f)
        val from = if (i == 0 || lateSelection) sweepInitialCenter else sweepTargets[i - 1]
        val target = sweepTargets[i]
        val current = if (p >= 1f) target else from + (target - from) * p
        if (finishAt == null) return current
        if (p >= 1f && finishProgress >= 1f) return sweepFinalCenter
        // The finish changes the gradient's model target while the current syllable still
        // contributes its animated offset. Pin its index so later syllables cannot take over.
        val delta = if (i == sweepStarts.lastIndex) lastSweepFinishDelta else sweepFinalCenter - target
        val center = current + delta * finishProgress
        return if (rtl) center.coerceAtLeast(sweepFinalCenter) else center.coerceAtMost(sweepFinalCenter)
    }
}
