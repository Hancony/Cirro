package com.nevoit.cirro.ui

import android.icu.text.BreakIterator
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import com.nevoit.cirro.R
import com.nevoit.material.core.component.Text
import com.nevoit.material.theme.local.LocalContentColor
import com.nevoit.material.theme.local.LocalTextStyle
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Keeps the explicit badge after the last visible title character, including when ellipsized.
 * Measures and draws the same paragraph, without subcomposition or a second Text layout.
 * Unbounded width preserves the full text and badge; scrolling belongs to the caller's modifier.
 */
@Composable
fun ExplicitText(
    text: String,
    explicit: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    explicitColor: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    require(minLines > 0 && maxLines >= minLines)
    if (!explicit) {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign,
            overflow = TextOverflow.Ellipsis,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            onTextLayout = onTextLayout,
            style = style,
        )
        return
    }

    val textColor = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val resolvedStyle = resolveDefaults(
        style.merge(
            color = textColor,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign ?: TextAlign.Unspecified,
        ),
        LocalLayoutDirection.current,
    )
    val badgePainter = painterResource(R.drawable.explicit)
    val title = remember(text) { ExplicitTextContent(text.trimEnd()) }
    val badgeColor = explicitColor.takeOrElse { textColor.copy(alpha = 0.5f) }
    val semantics = Modifier.clearAndSetSemantics {
        this.text = AnnotatedString(text)
        stateDescription = "含露骨内容"
    }
    // Retain the source and final paragraph ourselves instead of caching every truncation probe.
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    val layoutStyle = resolvedStyle.copy(color = Color.Unspecified)
    val measureCache = remember(title, textMeasurer, layoutStyle, softWrap, maxLines) {
        ExplicitTextMeasureCache()
    }
    val drawing = remember { mutableStateOf<TextLayoutResult?>(null) }
    val badgeTint = remember(badgeColor) { ColorFilter.tint(badgeColor) }

    Layout(
        content = {},
        modifier = modifier
            .then(semantics)
            .drawBehind {
                val result = drawing.value ?: return@drawBehind
                drawText(result, color = textColor)
                val badge = result.placeholderRects.singleOrNull() ?: return@drawBehind
                translate(badge.left, badge.top) {
                    with(badgePainter) { draw(size = badge.size, colorFilter = badgeTint) }
                }
            },
    ) { _, constraints ->
        val badgeSize = minOf(resolvedStyle.fontSize.toPx(), constraints.maxWidth.toFloat())
            .coerceAtLeast(1f).toSp()
        val placeholder = Placeholder(badgeSize, badgeSize, PlaceholderVerticalAlign.TextCenter)
        val minimumHeight = if (minLines == 1) 0 else {
            val metrics = measureCache.minimumLineMetrics?.takeUnless {
                it.first.multiParagraph.intrinsics.hasStaleResolvedFonts ||
                    it.second.multiParagraph.intrinsics.hasStaleResolvedFonts
            } ?: (
                textMeasurer.measure("H", style = layoutStyle) to
                    textMeasurer.measure("H\nH", style = layoutStyle)
                ).also { measureCache.minimumLineMetrics = it }
            val firstLine = metrics.first.multiParagraph.height
            val twoLines = metrics.second.multiParagraph.height
            ceil(firstLine + (twoLines - firstLine) * (minLines - 1))
                .coerceIn(0f, constraints.maxHeight.toFloat()).toInt()
        }
        val result = fitExplicitText(
            content = title,
            measurer = textMeasurer,
            style = layoutStyle,
            placeholder = placeholder,
            constraints = constraints.copy(
                minHeight = maxOf(constraints.minHeight, minimumHeight),
            ),
            softWrap = softWrap,
            maxLines = maxLines,
            cache = measureCache,
        )
        drawing.value = result
        onTextLayout?.invoke(result)
        layout(
            result.size.width,
            result.size.height,
            mapOf(
                FirstBaseline to result.firstBaseline.roundToInt(),
                LastBaseline to result.lastBaseline.roundToInt(),
            ),
        ) {}
    }
}

private fun fitExplicitText(
    content: ExplicitTextContent,
    measurer: TextMeasurer,
    style: TextStyle,
    placeholder: Placeholder,
    constraints: Constraints,
    softWrap: Boolean,
    maxLines: Int,
    cache: ExplicitTextMeasureCache,
): TextLayoutResult {
    val cached = cache.result
    // Reading font staleness also observes asynchronous font resolution in the measure phase.
    if (cache.constraints == constraints && cache.placeholder == placeholder && cached != null &&
        cache.sourceIntrinsics?.hasStaleResolvedFonts == false &&
        !cached.multiParagraph.intrinsics.hasStaleResolvedFonts
    ) {
        return cached
    }

    fun measure(candidate: AnnotatedString): TextLayoutResult {
        val badgeOffset = candidate.lastIndex
        return measurer.measure(
            text = candidate,
            style = style,
            placeholders = listOf(AnnotatedString.Range(placeholder, badgeOffset, badgeOffset + 1)),
            overflow = TextOverflow.Clip,
            softWrap = softWrap,
            maxLines = maxLines,
            constraints = constraints,
        )
    }

    fun fits(result: TextLayoutResult): Boolean {
        if (result.placeholderRects.singleOrNull() == null) return false
        val badgeOffset = result.layoutInput.placeholders.single().start
        val badgeLine = result.getLineForOffset(badgeOffset)
        // Placeholder coordinates can overhang the integer layout bounds due to font metrics and
        // alignment. Only the paragraph's own overflow result decides whether text needs truncation.
        return !result.hasVisualOverflow &&
            (badgeOffset == 0 || result.getLineStart(badgeLine) < badgeOffset - 1)
    }

    // Ellipsis is produced by the fitting step. Native ellipsizing can hide the inline placeholder
    // even when the complete title fits, especially in a centred wrap-content paragraph.
    val full = measure(content.annotated)
    cache.sourceIntrinsics = full.multiParagraph.intrinsics
    cache.constraints = constraints
    cache.placeholder = placeholder
    if (fits(full)) return full.also { cache.result = it }

    val text = content.text
    val iterator = content.characterBreaks
    var best: TextLayoutResult? = null
    var previousEnd = -1
    var previousCandidate: TextLayoutResult? = null
    var low = 0
    // Word wrapping is not a safe upper bound: the next word may fit partially before the ellipsis.
    var high = text.lastIndex
    while (low <= high) {
        val middle = (low + high).ushr(1)
        // Query only the boundaries needed by the search instead of allocating every boundary.
        val boundary = if (iterator.isBoundary(middle)) middle else iterator.preceding(middle)
        var end = boundary
        while (end > 0 && text[end - 1].isWhitespace()) end--
        val candidate = if (end == previousEnd) {
            checkNotNull(previousCandidate)
        } else {
            measure(explicitTitle(text, end, ellipsized = true)).also {
                previousEnd = end
                previousCandidate = it
            }
        }
        if (fits(candidate)) {
            best = candidate
            low = iterator.following(boundary)
        } else {
            high = boundary - 1
        }
    }
    return (best ?: measure(EmptyExplicitTitle)).also { cache.result = it }
}

private class ExplicitTextContent(val text: String) {
    val annotated = explicitTitle(text)
    val characterBreaks: BreakIterator by lazy(LazyThreadSafetyMode.NONE) {
        BreakIterator.getCharacterInstance().also { it.setText(text) }
    }
}

private class ExplicitTextMeasureCache {
    var constraints: Constraints? = null
    var sourceIntrinsics: MultiParagraphIntrinsics? = null
    var result: TextLayoutResult? = null
    var minimumLineMetrics: Pair<TextLayoutResult, TextLayoutResult>? = null
    var placeholder: Placeholder? = null
}

private fun explicitTitle(
    title: String,
    end: Int = title.length,
    ellipsized: Boolean = false,
): AnnotatedString = AnnotatedString.Builder(end + if (ellipsized) 3 else 2).apply {
    append(title, 0, end)
    if (ellipsized) append('…')
    // A non-breaking space keeps the badge attached to the final character, not on its own line.
    if (length > 0) append('\u00A0')
    appendInlineContent(ExplicitBadgeId, "\uFFFC")
}.toAnnotatedString()

private const val ExplicitBadgeId = "explicit"
private val EmptyExplicitTitle = explicitTitle("")
