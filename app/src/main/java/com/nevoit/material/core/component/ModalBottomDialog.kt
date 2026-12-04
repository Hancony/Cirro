package com.nevoit.material.core.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nevoit.kinetic.layout.indicator.ScrollIndicatorSpec
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.core.modifier.thenIf
import com.nevoit.material.navigation.shape.deviceCornerShape
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Springs
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy

@Composable
internal fun ModalBottomDialogLayer(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.(dismiss: () -> Unit) -> Unit = {},
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val contentLayer = rememberGraphicsLayer()
    val scrollState = rememberLazyListState()
    val needsScroll by remember {
        derivedStateOf { scrollState.canScrollBackward || scrollState.canScrollForward }
    }
    var ready by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val dismissing = !expanded
    val scrimAlpha by animateFloatAsState(if (visible) 0.4f else 0f, tween(200))
    val latestOnClosed by rememberUpdatedState(onClosed)
    val padding = BottomPopupMenuDefaults.Padding
    val shape = deviceCornerShape(padding = padding, minRadius = 24.dp)
    val scrollIndicator = remember(shape) {
        ScrollIndicatorSpec(
            startPadding = maxOf(shape.cornerRadii.topStart, shape.cornerRadii.topEnd),
            endPadding = maxOf(shape.cornerRadii.bottomStart, shape.cornerRadii.bottomEnd),
        )
    }
    val colors = MaterialTheme.colors
    LaunchedEffect(ready, expanded) {
        if (!ready) {
            if (!expanded) latestOnClosed()
            return@LaunchedEffect
        }
        visible = expanded
        if (expanded) {
            progress.animateTo(1f, Springs.smooth(250, -0.1, 0.0001f))
        } else {
            progress.animateTo(0f, Springs.smooth(250, -0.1, 0.0001f))
            latestOnClosed()
        }
    }

    fun dismiss() {
        if (!dismissing) onDismiss()
    }

    BottomSheetBackScope(onBack = {}, enabled = !dismissing) {
        Box(modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrimAlpha }
                    .background(Color.Black)
                    .then(
                        if (!dismissing) {
                            Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    ).consume()
                                    do {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        event.changes.forEach { it.consume() }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                        } else Modifier
                    ),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(PaddingValues(padding))
                    .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.ime))
                    .thenIf(progress.value != 1f) {
                        cornerMaskClip(shape)
                    },
            ) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationY = (1f - progress.value) * size.height
                            compositingStrategy = if (progress.isRunning) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                        }
                        .cornerMaskClip(shape)
                        .background(colors.elevatedCardBackground)
                        .thenIf(!dismissing) {
                            semantics {
                                dialog()
                                isTraversalGroup = true
                            }
                        }
                        .drawWithContent {
                            if (!dismissing) drawContent()
                            contentLayer.compositingStrategy = if (progress.isRunning) {
                                LayerCompositingStrategy.Offscreen
                            } else {
                                LayerCompositingStrategy.Auto
                            }
                            drawLayer(contentLayer)
                        },
                ) {
                    Layout(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer()
                            .drawWithContent {
                                // Keep recording separate from replay so unplacing live content cannot erase the exit frame.
                                if (!dismissing) {
                                    contentLayer.record { this@drawWithContent.drawContent() }
                                }
                            },
                        content = {
                            Box {
                                VerticalStack(
                                    modifier = Modifier.fillMaxWidth(),
                                    state = scrollState,
                                    contentPadding = PaddingValues(0.dp),
                                    userScrollEnabled = needsScroll && !dismissing,
                                    alwaysOverscroll = false,
                                    scrollIndicator = scrollIndicator,
                                ) {
                                    // One item measures ordinary Column content at its full height without recomposing it twice.
                                    item(key = "content") {
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .layout { measurable, constraints ->
                                                    val placeable = measurable.measure(constraints)
                                                    layout(placeable.width, placeable.height) {
                                                        placeable.placeRelative(0, 0)
                                                        if (!ready) ready = true
                                                    }
                                                },
                                        ) {
                                            content(::dismiss)
                                        }
                                    }
                                }
                                // The overlay follows the panel bounds without determining its wrapped height.
                                Box(Modifier.matchParentSize()) {
                                    overlay(::dismiss)
                                }
                            }
                        },
                    ) { measurables, constraints ->
                        val placeable = measurables.single().measure(constraints)
                        val snapshot = contentLayer.size
                        val useSnapshot = dismissing && snapshot != IntSize.Zero
                        layout(
                            if (useSnapshot) snapshot.width else placeable.width,
                            if (useSnapshot) snapshot.height else placeable.height,
                        ) {
                            // Keep drawing the snapshot while removing the live controls from hit testing.
                            if (!dismissing) placeable.placeRelative(0, 0)
                        }
                    }
                }
            }
        }
    }
}
