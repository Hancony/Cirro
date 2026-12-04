package com.nevoit.cirro.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nevoit.material.core.layout.isScrolledPast
import com.nevoit.material.core.modifier.smoothGradient
import com.nevoit.material.core.utility.rememberColorProducer

/** 常驻层（MiniPlayer + 底栏 + 上下留白）在导航条 inset 之外占的高度。 */
private val BottomShadeContentHeight = 156.dp + 24.dp
private val BottomShadeTouchHeight = 156.dp - 12.dp
internal val TopShadeContentHeight = 72.dp + 48.dp

@Composable
internal fun rememberTopShadeAlpha(visible: Boolean): State<Float> = animateFloatAsState(
    targetValue = if (visible) 1f else 0f,
    animationSpec = tween(durationMillis = 200),
    label = "topShadeAlpha",
)

/**
 * 页面自己的底部 shade：MiniPlayer + 底栏底下那道往页面底色里融的渐变。
 *
 * shade 固定在页面内而不挂在常驻层上——每页拿自己的底色画，详情页进来
 * shade 自然是封面色，返回时也跟着页面一起滑走。渐变参数与原常驻 shade 一致。
 */
@Composable
fun BoxScope.BottomShade(
    color: ColorProducer,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .smoothGradient(
                color = color,
                start = 0f,
                end = 0.5f,
                intensity = 0.8f,
            )
            // 渐变保留完整高度，触摸区域从 MiniPlayer 顶部上方 12dp 开始。
            .padding(top = BottomShadeContentHeight - BottomShadeTouchHeight)
            .clickable(
                interactionSource = null,
                indication = null,
            ) {}
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .height(BottomShadeTouchHeight)
    )
}

@Composable
fun BoxScope.BottomShade(
    color: Color,
    modifier: Modifier = Modifier,
) = BottomShade(color = rememberColorProducer(color), modifier = modifier)

@Composable
fun BoxScope.TopShade(
    color: ColorProducer,
    alpha: () -> Float = { 1f },
    modifier: Modifier = Modifier,
    fadeStart: Float = 0.5f,
) {
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .graphicsLayer { this.alpha = alpha() }
            .fillMaxWidth()
            .smoothGradient(color = color, start = 1f, end = fadeStart, intensity = 0.8f)
            .statusBarsPadding()
            .then(modifier),
    )
}

@Composable
fun BoxScope.TopShade(
    color: Color,
    alpha: () -> Float = { 1f },
    modifier: Modifier = Modifier,
    fadeStart: Float = 0.5f,
) = TopShade(
    color = rememberColorProducer(color),
    alpha = alpha,
    modifier = modifier,
    fadeStart = fadeStart,
)

@Composable
internal fun rememberTopShadeAlpha(listState: LazyListState): State<Float> {
    val threshold = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp
    val visible by listState.isScrolledPast(threshold)
    return rememberTopShadeAlpha(visible)
}

@Composable
internal fun rememberTopShadeAlpha(listState: LazyGridState): State<Float> {
    val threshold = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp
    val visible by listState.isScrolledPast(threshold)
    return rememberTopShadeAlpha(visible)
}
