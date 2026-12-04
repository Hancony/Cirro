package com.nevoit.cirro.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.nevoit.cirro.R
import com.nevoit.material.core.component.Icon
import kotlinx.coroutines.delay
import com.kyant.shapes.RoundedRectangle
import com.nevoit.sfcompose.symbols.SFSymbol
import com.nevoit.sfcompose.symbols.SFSymbols
import com.nevoit.sfcompose.symbols.SymbolEffect
import com.nevoit.sfcompose.symbols.SymbolScale
import com.nevoit.sfcompose.symbols.rememberSFSymbol

@Composable
internal fun rememberMvSeekMotion(): MvSeekMotion = remember { MvSeekMotion() }

@Composable
internal fun MvSeekSymbol(
    forward: Boolean,
    tint: Color,
    state: MvSeekMotion,
    pointSize: Dp = 32.dp,
    interactionSource: InteractionSource = state.interactionSource,
) {
    val symbol = rememberSFSymbol(
        if (forward) SFSymbols.One5.Arrow.Trianglehead.Clockwise.Animated
            else SFSymbols.One5.Arrow.Trianglehead.Counterclockwise.Animated,
        scale = SymbolScale.Small,
    )
    val pressed by interactionSource.collectIsPressedAsState()
    DisposableEffect(state) { onDispose { state.finish() } }
    LaunchedEffect(state, state.generation, symbol, pressed) {
        if (symbol != null && !pressed) state.resume()
    }
    if (symbol == null) {
        Box(Modifier.size(pointSize))
        return
    }
    SFSymbol(
        symbol = symbol,
        contentDescription = if (forward) "快进 15 秒" else "快退 15 秒",
        tint = tint,
        modifier = Modifier.size(pointSize),
        pointSize = pointSize,
        rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl,
        effect = if (!state.requested) SymbolEffect.None
            else if (forward) SymbolEffect.RotateClockwise else SymbolEffect.RotateCounterclockwise,
        elapsedSeconds = { state.elapsed.value },
    )
}

@Composable
internal fun MvPlayerStage(
    expansion: PlayerExpansionState,
    video: NowPlaying,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val ratio = video.videoAspectRatio?.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
        val width = minOf(maxWidth, maxHeight * ratio, CoverSideCap)
        MvExpandedVideo(expansion, video, Modifier.width(width).height(width / ratio))
    }
}

@Composable
private fun MvExpandedVideo(
    expansion: PlayerExpansionState,
    video: NowPlaying,
    modifier: Modifier,
) {
    val layer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val expandedShape = remember { RoundedRectangle(16.dp) }
    val hint = remember(video.id) { mutableStateOf(false) }
    val expanded = expansion.controller.isExpanded
    LaunchedEffect(hint.value, expanded) {
        if (!expanded) hint.value = false
        else if (hint.value) {
            delay(3_000)
            hint.value = false
        }
    }
    DisposableEffect(expansion, layer) {
        expansion.targetCoverLayer = layer
        onDispose {
            expansion.targetCoverLayer = null
            expansion.targetCoverContent = null
            expansion.targetCoverTransform = null
            expansion.targetCoverOpaque = false
        }
    }
    val content: @Composable () -> Unit = remember(expansion, layer, video.id, video.cover, hint) {
        {
            Box(Modifier.fillMaxSize().drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
            }.background(Color.Black)) {
                MvVideoArtwork(expansion.mvVideoArtwork, Modifier.fillMaxSize(), cover = video.cover)
                MvFullscreenHint(hint.value)
            }
        }
    }
    SideEffect {
        expansion.targetCoverContent = content
        expansion.targetCoverOpaque = true
        expansion.targetCoverTransparent = false
        expansion.targetCoverAlpha = { 1f }
        expansion.targetCoverBackground = Color.Black
        expansion.targetCoverShape = { size ->
            with(density) {
                val progress = expansion.progress.coerceIn(0f, 1f)
                if (progress >= 1f) expandedShape else {
                    val scale = lerp(expansion.sourceCoverBounds.width / size.width, 1f, progress)
                    val radius = lerp(MiniPlayerCoverRadius.toPx(), 16.dp.toPx(), progress)
                    RoundedRectangle((radius / scale.coerceAtLeast(0.0001f)).toDp())
                }
            }
        }
        expansion.targetCoverTransform = {
            val progress = expansion.progress.coerceIn(0f, 1f)
            val source = expansion.sourceCoverBounds
            val target = expansion.targetCoverBounds
            scaleX = lerp(source.width / size.width.coerceAtLeast(1), 1f, progress)
            scaleY = lerp(source.height / size.height.coerceAtLeast(1), 1f, progress)
            translationX = lerp(source.center.x - target.center.x, 0f, progress)
            val dip = expansion.sourceBounds.top.coerceAtLeast(0f) * ExpandedCoverDipFraction *
                progress * (1f - progress)
            translationY = lerp(source.center.y - target.center.y, 0f, progress) + dip
        }
    }
    // The replayed video layer is visually translated by PlayerExpansion. Input belongs to
    // this placed anchor so its hit area follows the actual video, rather than the replay origin.
    Box(modifier.onGloballyPositioned(expansion::onTargetCoverPositioned).clickable(
        enabled = expanded,
        interactionSource = null,
        indication = null,
        role = Role.Button,
        onClickLabel = if (hint.value) "隐藏视频操作" else "显示视频操作",
    ) { hint.value = !hint.value }, contentAlignment = Alignment.Center) {
        if (hint.value && expanded) Box(Modifier.size(72.dp).semantics {
            contentDescription = "横屏全屏播放"
        }.clickable(interactionSource = null, indication = null, role = Role.Button) {
            hint.value = false
            expansion.mvVideoArtwork.fullscreen.open(video.id)
        })
    }
}

@Composable
private fun MvFullscreenHint(visible: Boolean) {
    val alpha = animateFloatAsState(if (visible) 1f else 0f, tween(180), label = "MvFullscreenHint")
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }
        .background(Color.Black.copy(alpha = .45f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.arrow_up_left_and_arrow_down_right), null,
            modifier = Modifier.size(32.dp), tint = Color.White)
    }
}
