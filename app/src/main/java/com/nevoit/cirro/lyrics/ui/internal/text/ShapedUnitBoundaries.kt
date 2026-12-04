package com.nevoit.cirro.lyrics.ui.internal.text

import com.nevoit.cirro.lyrics.ui.profile.*

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// 上游是 KMP 的 expect（jvm 侧用 java.text.BreakIterator，Android 侧用 android.icu）。
// Cirro 只有 Android，直接留 android.icu 实现。
internal fun graphemeBoundaries(text: String): BooleanArray {
    val result = BooleanArray(text.length + 1)
    if (android.os.Build.VERSION.SDK_INT >= 24) {
        val iterator = android.icu.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT)
        iterator.setText(text)
        var boundary = iterator.first()
        while (boundary != android.icu.text.BreakIterator.DONE) {
            result[boundary] = true
            boundary = iterator.next()
        }
    } else {
        // 更老的 Unicode 数据切不准现代 emoji / 印度语连写，索性整段不切（保住塑形上下文）。
        result[0] = true
        result[text.length] = true
    }
    return result
}

/**
 * Advance boxes are not ink bounds. Before allowing independent transforms, keep a grapheme
 * together and require an empty raster column at the proposed cut. This deliberately merges
 * ambiguous boundaries instead of reshaping isolated characters and losing joining/kerning. It uses
 * the same raster scale as the text atlas and runs only during preparation.
 */
internal fun protectShapedUnits(
    units: List<ProfileTextUnit>,
    adjustInkCuts: Boolean = false,
): List<ProfileTextUnit> {
    if (units.size < 2) return units
    val result = ArrayList<ProfileTextUnit>(units.size)
    var begin = 0
    while (begin < units.size) {
        val layout = units[begin].layout
        var end = begin + 1
        while (end < units.size && units[end].layout === layout) end++
        if (end == begin + 1) {
            result.add(units[begin])
        } else {
            val boundaries = graphemeBoundaries(layout.layoutInput.text.text)
            val cuts =
                FloatArray(end - begin - 1) { index ->
                    val a = units[begin + index]
                    val b = units[begin + index + 1]
                    when {
                        a.sourceRange == null || b.sourceRange == null -> Float.NaN
                        a.sourceRange.max != b.sourceRange.min || !boundaries[a.sourceRange.max] ->
                            Float.NaN
                        a.width <= 0f || b.width <= 0f -> Float.NaN
                        a.right <= b.left -> a.right
                        b.right <= a.left -> a.left
                        else -> Float.NaN
                    }
                }
            val lower = if (adjustInkCuts) FloatArray(cuts.size) { i ->
                val a = units[begin + i]; val b = units[begin + i + 1]
                minOf((a.left + a.right) / 2f, (b.left + b.right) / 2f)
            } else null
            val upper = if (adjustInkCuts) FloatArray(cuts.size) { i ->
                val a = units[begin + i]; val b = units[begin + i + 1]
                maxOf((a.left + a.right) / 2f, (b.left + b.right) / 2f)
            } else null
            val clear = clearInkCuts(layout, cuts, lower, upper)
            val slices = units.subList(begin, end).toMutableList()
            if (adjustInkCuts) for (i in clear.indices) {
                val cut = clear[i]
                if (!cut.isFinite()) continue
                val a = slices[i]; val b = slices[i + 1]
                if (a.left < b.left) {
                    slices[i] = a.withInkRange(a.left, cut)
                    slices[i + 1] = b.withInkRange(cut, b.right)
                } else {
                    slices[i] = a.withInkRange(cut, a.right)
                    slices[i + 1] = b.withInkRange(b.left, cut)
                }
            }
            var first = 0
            for (index in begin until end - 1) {
                val a = units[index].sourceRange
                val b = units[index + 1].sourceRange
                val safeSource = a != null && b != null && a.max == b.min && boundaries[a.max]
                if (safeSource && clear[index - begin].isFinite()) {
                    result.add(mergeShapedUnits(slices, first, index - begin + 1))
                    first = index - begin + 1
                }
            }
            result.add(mergeShapedUnits(slices, first, slices.size))
        }
        begin = end
    }
    return result
}

private fun ProfileTextUnit.withInkRange(left: Float, right: Float): ProfileTextUnit = copy(
    left = left,
    right = right,
    timing = if (left == this.left) timing else timing.map {
        it.copy(left = it.left + this.left - left, right = it.right + this.left - left)
    },
)

private fun mergeShapedUnits(units: List<ProfileTextUnit>, begin: Int, end: Int): ProfileTextUnit {
    if (end == begin + 1) return units[begin]
    val first = units[begin]
    var left = first.left
    var right = first.right
    var start = first.start
    var finish = first.end
    var animationStart = first.animation.start
    var animationEnd = first.animation.end
    for (index in begin + 1 until end) {
        val unit = units[index]
        left = minOf(left, unit.left)
        right = maxOf(right, unit.right)
        start = minOf(start, unit.start)
        finish = maxOf(finish, unit.end)
        animationStart = minOf(animationStart, unit.animation.start)
        animationEnd = maxOf(animationEnd, unit.animation.end)
    }
    val timing = ArrayList<ProfileTiming>()
    val phonetics = ArrayList<String>()
    for (index in begin until end) {
        val unit = units[index]
        for (part in unit.timing) timing.add(
            part.copy(left = part.left + unit.left - left, right = part.right + unit.left - left)
        )
        unit.phonetic?.let(phonetics::add)
    }
    return first.copy(
        left = left,
        right = right,
        start = start,
        end = finish,
        timing = timing,
        phonetic = phonetics.joinToString(" ").ifEmpty { null },
        animation = ProfileAnimationUnit(animationStart, animationEnd),
        sourceRange =
            first.sourceRange?.let { range ->
                units[end - 1].sourceRange?.let { TextRange(range.min, it.max) }
            },
    )
}

private fun clearInkCuts(
    layout: TextLayoutResult, cuts: FloatArray, lower: FloatArray?, upper: FloatArray?,
): FloatArray {
    val clear = cuts.copyOf()
    if (clear.none { it.isFinite() }) return clear
    // Bound scratch memory even for an exceptionally long, unwrapped source syllable.
    val tileWidth = minOf(2048, layout.size.width.coerceAtLeast(1))
    val padding = layout.size.height.coerceAtLeast(1)
    val horizontalPadding = if (lower != null) padding else 0
    val scratchWidth = tileWidth + 2 * horizontalPadding
    val height = layout.size.height + padding * 2
    val pixels = IntArray(scratchWidth * height)
    val tiles = mutableMapOf<Int, MutableList<Int>>()
    for (index in cuts.indices) {
        if (!clear[index].isFinite()) continue
        val cut = cuts[index]
        if (cut <= 0f || cut >= layout.size.width) {
            clear[index] = Float.NaN
            continue
        }
        tiles.getOrPut(cut.toInt() / tileWidth) { mutableListOf() }.add(index)
    }
    for ((tile, indices) in tiles) {
        val origin = tile * tileWidth - horizontalPadding
        val bitmap = ImageBitmap(scratchWidth, height)
        CanvasDrawScope().draw(
            layout.layoutInput.density,
            LayoutDirection.Ltr,
            Canvas(bitmap),
            Size(scratchWidth.toFloat(), height.toFloat()),
        ) {
            drawText(layout, Color.White, topLeft = Offset(-origin.toFloat(), padding.toFloat()))
        }
        bitmap.readPixels(pixels)
        val columns = ByteArray(scratchWidth)
        fun emptyColumn(x: Int): Boolean {
            if (columns[x] == 0.toByte()) {
                columns[x] = 1
                for (y in 0 until height) if (pixels[y * scratchWidth + x] ushr 24 != 0) {
                    columns[x] = 2
                    break
                }
            }
            return columns[x] == 1.toByte()
        }
        for (index in indices) {
            val cut = cuts[index]
            if (lower != null && upper != null) {
                // Advance edges can cross ink even when the shaped letters have a clear gap.
                // Move both clip edges to the same empty pixel column without reshaping the run.
                clear[index] = nearestEmptyInkCut(
                    cut, maxOf(lower[index], origin.toFloat()),
                    minOf(upper[index], (origin + scratchWidth - 1).toFloat()),
                ) { emptyColumn(it - origin) }
                continue
            }
            val column = floor(cut).toInt() - origin
            // Include both pixels touched by a fractional clip, plus one pixel of guard.
            for (x in maxOf(0, column - 1)..minOf(scratchWidth - 1, column + 1))
                if (!emptyColumn(x)) { clear[index] = Float.NaN; break }
        }
    }
    return clear
}

internal fun nearestEmptyInkCut(
    preferred: Float, lower: Float, upper: Float, emptyColumn: (Int) -> Boolean,
): Float {
    val first = ceil(lower).toInt()
    val last = floor(upper).toInt()
    if (first > last) return Float.NaN
    val center = preferred.roundToInt().coerceIn(first, last)
    if (emptyColumn(center)) return center.toFloat()
    for (distance in 1..maxOf(center - first, last - center)) {
        val nearer = if (preferred <= center) center - distance else center + distance
        if (nearer in first..last && emptyColumn(nearer)) return nearer.toFloat()
        val farther = 2 * center - nearer
        if (farther in first..last && emptyColumn(farther)) return farther.toFloat()
    }
    return Float.NaN
}
