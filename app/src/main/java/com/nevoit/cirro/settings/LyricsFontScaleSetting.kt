package com.nevoit.cirro.settings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.UnevenRoundedRectangle
import com.nevoit.cirro.data.LyricsFontScale
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Springs
import kotlin.math.roundToInt

@Composable
internal fun LyricsFontScaleSetting(value: Float, onValueChange: (Float) -> Unit) {
    val colors = MaterialTheme.colors
    var draft by remember(value) { mutableFloatStateOf(value) }
    val commit by rememberUpdatedState(onValueChange)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = "字号", style = MaterialTheme.type.body)
            Text(
                text = LyricsFontScale.label(draft),
                style = MaterialTheme.type.body,
                color = colors.contentVariant,
            )
        }
        VGap(8.dp)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val direction = LocalLayoutDirection.current
            val rtl = direction == LayoutDirection.Rtl
            val interactionSource = remember { MutableInteractionSource() }
            val dragging by interactionSource.collectIsDraggedAsState()
            var touching by remember { mutableStateOf(false) }
            val restingThumbWidth = 4.dp
            val thumbWidth = animateDpAsState(
                targetValue = if (touching || dragging) 8.dp else restingThumbWidth,
                animationSpec = Springs.smooth(durationMillis = 160),
                label = "LyricsFontScaleThumbWidth",
            )
            val thumbHeight = 32.dp
            val width = with(density) { maxWidth.toPx() }
            // Press feedback must not change the distance needed to cross a detent.
            val inset = with(density) { restingThumbWidth.toPx() / 2f }
            val travel = (width - inset * 2f).coerceAtLeast(1f)
            val stepWidth = travel / LyricsFontScale.Intervals
            val initialIndex = ((value - LyricsFontScale.Min) / LyricsFontScale.Step).roundToInt()
            val drag = remember(value) { DetentSliderDrag(LyricsFontScale.Intervals, initialIndex) }
            var thumbTarget by remember(value) { mutableFloatStateOf(initialIndex.toFloat()) }
            val thumbPosition = animateFloatAsState(
                targetValue = thumbTarget,
                animationSpec = Springs.smooth(durationMillis = 220, visibilityThreshold = 0.001f),
                label = "LyricsFontScaleDetent",
            )
            val haptic = LocalHapticFeedback.current
            val capsule = remember { Capsule() }
            val trackHeight = 6.dp
            val startTrackShape = remember {
                UnevenRoundedRectangle(
                    topStart = trackHeight / 2, bottomStart = trackHeight / 2,
                    topEnd = 2.dp, bottomEnd = 2.dp,
                )
            }
            val endTrackShape = remember {
                UnevenRoundedRectangle(
                    topStart = 2.dp, bottomStart = 2.dp,
                    topEnd = trackHeight / 2, bottomEnd = trackHeight / 2,
                )
            }

            fun valueAt(x: Float): Float {
                val fraction = ((x - inset) / travel).coerceIn(0f, 1f)
                return LyricsFontScale.snap(
                    LyricsFontScale.Min + (if (rtl) 1f - fraction else fraction) *
                            (LyricsFontScale.Max - LyricsFontScale.Min),
                )
            }

            fun select(requested: Float) {
                draft = LyricsFontScale.snap(requested)
                drag.select(((draft - LyricsFontScale.Min) / LyricsFontScale.Step).roundToInt())
                thumbTarget = drag.targetPosition
                commit(draft)
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(thumbHeight + 16.dp)
                    .semantics {
                        contentDescription = "字号"
                        stateDescription = LyricsFontScale.label(draft)
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            draft, LyricsFontScale.range, LyricsFontScale.Intervals - 1,
                        )
                        setProgress { requested ->
                            val snapped = LyricsFontScale.snap(requested)
                            if (draft == snapped) false else {
                                select(snapped)
                                true
                            }
                        }
                    }
                    .onKeyEvent { event ->
                        val next = when (event.key) {
                            Key.DirectionRight -> draft + if (rtl) -LyricsFontScale.Step else LyricsFontScale.Step
                            Key.DirectionLeft -> draft + if (rtl) LyricsFontScale.Step else -LyricsFontScale.Step
                            Key.DirectionUp -> draft + LyricsFontScale.Step
                            Key.DirectionDown -> draft - LyricsFontScale.Step
                            Key.MoveHome -> LyricsFontScale.Min
                            Key.MoveEnd -> LyricsFontScale.Max
                            else -> return@onKeyEvent false
                        }
                        if (event.type == KeyEventType.KeyDown) {
                            select(next)
                        }
                        true
                    }
                    .focusable(interactionSource = interactionSource)
                    .draggable(
                        state = rememberDraggableState { delta ->
                            val previous = drag.index
                            drag.dragBy((if (rtl) -delta else delta) / stepWidth)
                            draft =
                                LyricsFontScale.snap(LyricsFontScale.Min + drag.index * LyricsFontScale.Step)
                            thumbTarget = drag.targetPosition
                            if (drag.index != previous) {
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                        },
                        orientation = Orientation.Horizontal,
                        interactionSource = interactionSource,
                        onDragStarted = {
                            // Use displacement from the grab, not the finger's absolute track position.
                            drag.begin()
                            thumbTarget = drag.targetPosition
                        },
                        // Persist once on release; lyric layout should not rebuild at every tick.
                        onDragStopped = {
                            drag.end()
                            thumbTarget = drag.targetPosition
                            commit(draft)
                        },
                    )
                    .pointerInput(width, rtl, value) {
                        detectTapGestures(
                            onPress = {
                                touching = true
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    touching = false
                                }
                            },
                            onTap = { position -> select(valueAt(position.x)) },
                        )
                    },
            ) {
                val visualFraction =
                    (thumbPosition.value / LyricsFontScale.Intervals).coerceIn(0f, 1f)
                val thumbWidthPx = thumbWidth.value.toPx().coerceAtMost(size.width)
                val thumbX = thumbWidthPx / 2f +
                        (if (rtl) 1f - visualFraction else visualFraction) * (size.width - thumbWidthPx)
                val gap = thumbWidthPx / 2f + 4.dp.toPx()
                val trackHeightPx = trackHeight.toPx()
                val trackY = (2.dp + thumbHeight / 2).toPx() - trackHeightPx / 2f
                fun DrawScope.segment(
                    color: Color, x: Float, y: Float, w: Float, h: Float,
                    shape: Shape = capsule,
                ) {
                    if (w <= 0f) return
                    val outline = shape.createOutline(Size(w, h), direction, this)
                    translate(x, y) { drawOutline(outline, color) }
                }
                segment(
                    if (rtl) colors.secondaryContainer else colors.primary,
                    0f, trackY, thumbX - gap, trackHeightPx,
                    shape = if (rtl) endTrackShape else startTrackShape,
                )
                segment(
                    if (rtl) colors.primary else colors.secondaryContainer,
                    thumbX + gap, trackY, size.width - thumbX - gap, trackHeightPx,
                    shape = if (rtl) startTrackShape else endTrackShape,
                )
                val tickSize = 3.dp.toPx()
                val tickColor = colors.contentVariant.copy(alpha = 0.35f)
                for (index in 0..LyricsFontScale.Intervals) {
                    val tickFraction = index.toFloat() / LyricsFontScale.Intervals
                    val x = tickSize / 2f +
                            (if (rtl) 1f - tickFraction else tickFraction) * (size.width - tickSize)
                    segment(
                        tickColor,
                        x - tickSize / 2f, (thumbHeight + 8.dp).toPx(), tickSize, tickSize,
                    )
                }
                segment(
                    colors.primary,
                    thumbX - thumbWidthPx / 2f,
                    2.dp.toPx(),
                    thumbWidthPx,
                    thumbHeight.toPx()
                )
            }
        }
    }
}
