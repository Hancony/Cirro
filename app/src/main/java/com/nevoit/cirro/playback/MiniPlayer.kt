package com.nevoit.cirro.playback

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.ui.ExplicitText
import com.nevoit.cirro.playback.vinyl.PlayerVinylArtworkState
import com.nevoit.cirro.playback.vinyl.rememberPlayerVinylPlaceholderPainter
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.interaction.pressable
import com.nevoit.material.core.modifier.drawBackground
import com.nevoit.material.core.modifier.marquee
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.theme.MaterialTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 吸底的迷你播放条。没有在放的歌时不渲染。
 *
 * 颜色一律收 producer：详情页进出时这些颜色是动画态（底栏跟着封面走），传值会让调用方
 * 每帧重组一次；传 producer 就只有 draw 阶段去读，颜色变化只失效绘制。
 * 容器反色（深色页浅胶囊）时，调用方把文字色一起换掉。
 *
 * 位置心跳只在 Canvas 的绘制期读取；歌曲、播放状态和错误独立订阅，避免封面和按钮跟着重组。
 */
@Composable
fun MiniPlayer(
    stateFlow: StateFlow<PlaybackState>,
    onClick: () -> Unit,
    onTogglePlay: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.cardBackground),
    contentColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.content),
    contentVariantColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.contentVariant),
    progressColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.primary),
    expansion: PlayerExpansionState? = null,
    vinylEnabled: Boolean = false,
) {
    val header by remember(stateFlow) {
        stateFlow.map { Triple(it.song, it.isPlayingOptimistic, it.error) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember {
        stateFlow.value.let {
            Triple(it.song, it.isPlayingOptimistic, it.error)
        }
    })
    val progressState = stateFlow.collectAsStateWithLifecycle()
    val song = header.first ?: return
    val useVinyl = vinylEnabled && !song.isMv
    val cover = song.cover.orEmpty()
    val localWaitExpired = remember(cover) { mutableStateOf(false) }
    LaunchedEffect(cover, expansion) {
        if (expansion != null) return@LaunchedEffect
        delay(PlayerArtworkWaitTimeoutMs)
        localWaitExpired.value = true
    }
    val waitExpired = expansion?.let { it.expandedArtworkExpiredCover == cover } ?: localWaitExpired.value
    val nextMotion = remember { SkipIconMotion() }
    val nextSeekMotion = rememberMvSeekMotion()
    val scope = rememberCoroutineScope()
    val boxWidth = LocalWindowInfo.current.containerDpSize.width - 24.dp
    val boxHeight = 56.dp
    val coverSize = MiniPlayerCoverSize
    val progressBarWidth = boxWidth - boxHeight
    val heightPx = LocalWindowInfo.current.containerSize.height.toFloat().coerceAtLeast(1f)
    val touchSlop = LocalViewConfiguration.current.touchSlop
    var dragDistance by remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { delta ->
        dragDistance += delta
        val controller = expansion?.controller
        if (controller != null && (controller.isDragging || delta < 0f)) {
            controller.onDrag(-delta / heightPx)
        }
    }

    val error = header.third
    val errorColor = rememberColorProducer(MaterialTheme.colors.error)
    val visual = remember(expansion, containerColor) {
        if (expansion == null) Modifier.drawBackground(containerColor)
        else Modifier
            .onGloballyPositioned(expansion::onSourcePositioned)
            .drawWithContent {
                // Keep the live foreground separate from the opaque container colour, so replaying
                // it during expansion cannot leave a small pill of the old colour behind.
                expansion.foregroundLayer.record { this@drawWithContent.drawContent() }
                if (!expansion.ownsVisual) {
                    expansion.foregroundLayer.alpha = 1f
                    drawRect(containerColor())
                    drawLayer(expansion.foregroundLayer)
                }
            }
    }
    val coverVisual = remember(expansion) {
        if (expansion == null) Modifier
        else Modifier
            .onGloballyPositioned(expansion::onSourceCoverPositioned)
            .drawWithContent {
                expansion.sourceCoverLayer.record { this@drawWithContent.drawContent() }
                // Exclude the cover from foreground replay instead of cutting out fractional edges.
                if (!expansion.ownsVisual) drawLayer(expansion.sourceCoverLayer)
            }
    }

    Box(
        modifier = modifier
            .then(
                if (expansion?.ownsVisual == true && expansion.controller.acceptsInput) {
                    Modifier.clearAndSetSemantics {}
                } else Modifier
            )
            .cornerMaskClip(Capsule())
            .then(visual)
            .height(boxHeight)
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStarted = { dragDistance = 0f },
                onDragStopped = { velocity ->
                    val controller = expansion?.controller
                    if (controller?.isDragging == true) controller.onDragEnd(-velocity / heightPx)
                    else if (controller == null && dragDistance < -touchSlop) onClick()
                },
            )
            // 整条可点：开播放页。里面的两个按钮自己消费事件，不会连带触发
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .padding(start = if (useVinyl) (boxHeight - coverSize) / 2 else 16.dp)
                    .width(if (song.isMv) coverSize * (song.videoAspectRatio ?: (16f / 9f)) else coverSize)
                    .height(coverSize)
                    .then(if (useVinyl) Modifier else Modifier.clip(RoundedRectangle(MiniPlayerCoverRadius)))
                    .then(coverVisual)
                    .then(if (useVinyl) Modifier else Modifier.background(MaterialTheme.colors.scrimNormal)),
            ) {
                if (useVinyl) {
                    val vinyl = expansion?.vinylArtwork ?: remember { PlayerVinylArtworkState() }
                    val painter = vinyl.painter?.takeIf { vinyl.cover == cover }
                    MiniPlayerCover(cover, painter, rememberPlayerVinylPlaceholderPainter(vinyl), waitExpired)
                } else if (song.isMv && expansion != null) {
                    MvVideoArtwork(expansion.mvVideoArtwork, Modifier.fillMaxSize(), cover = cover)
                } else MiniPlayerSquareCover(cover, waitExpired)
            }
            HGap(10.dp)
            Column(modifier = Modifier.weight(1f)) {
                MiniPlayerText(
                    text = song.title,
                    explicit = song.explicit,
                    explicitColor = contentVariantColor,
                    style = MaterialTheme.type.subHeadline2,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    restartKey = song.id,
                )
                MiniPlayerText(
                    text = error ?: song.artist,
                    style = MaterialTheme.type.footnote,
                    color = if (error != null) errorColor else contentVariantColor,
                    restartKey = song.id,
                )
            }
            HGap()
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .pressable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                CanvasPlayPauseIcon(
                    isPlaying = header.second,
                    modifier = Modifier.size(28.dp),
                    color = contentColor,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .pressable(interactionSource = if (song.isMv) nextSeekMotion.interactionSource else null, onClick = {
                        if (song.isMv) nextSeekMotion.replay() else nextMotion.play(scope)
                        onSkipNext()
                    }),
                contentAlignment = Alignment.Center,
            ) {
                if (song.isMv) MvSeekSymbol(forward = true, tint = contentColor(), state = nextSeekMotion, pointSize = 28.dp) else CanvasSkipIcon(
                    forward = true,
                    motion = nextMotion,
                    modifier = Modifier.size(28.dp),
                    color = contentColor,
                )
            }
            HGap(4.dp)
        }

        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .clip(Capsule())
                .width(progressBarWidth)
                .height(2.dp)
        ) {
            drawRect(
                color = progressColor(),
                size = size.copy(width = size.width * progressState.value.progress),
            )
        }
    }
}

// 文字色是组合期输入（要落进 TextStyle），只能在这一层读。颜色动画期间只有这两行文字重组，
// MiniPlayer 的封面、按钮、进度条都不动。
@Composable
private fun MiniPlayerText(
    text: String,
    style: TextStyle,
    color: ColorProducer,
    restartKey: Any?,
    fontWeight: FontWeight? = null,
    explicit: Boolean = false,
    explicitColor: ColorProducer? = null,
) {
    ExplicitText(
        text = text,
        explicit = explicit,
        explicitColor = explicitColor?.invoke() ?: Color.Unspecified,
        style = style.merge(textMotion = TextMotion.Animated),
        color = color(),
        fontWeight = fontWeight,
        maxLines = 1,
        modifier = Modifier
            .fillMaxWidth()
            .marquee(
                restartKey = restartKey,
                initialDelayMillis = 2000,
                startFadeOffset = 6.dp,
                endFadeOffset = 12.dp,
                spacing = 24.dp,
            ),
    )
}

@Composable
private fun MiniPlayerSquareCover(cover: String, waitExpired: Boolean) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { MiniPlayerCoverSize.roundToPx() }.coerceAtLeast(1)
    val request = remember(context, cover, sizePx) {
        ImageRequest.Builder(context).data(cover.takeIf { it.isNotEmpty() }).size(sizePx).build()
    }
    val painter = rememberAsyncImagePainter(request, contentScale = ContentScale.Crop)
    val loaded by painter.state.collectAsState()
    val placeholder = remember { ColorPainter(Color.Transparent) }
    val ready = (loaded as? AsyncImagePainter.State.Success)?.takeIf { it.result.request.data == cover }?.painter
    val failed = (loaded as? AsyncImagePainter.State.Error)?.result?.request?.data == cover
    MiniPlayerCover(cover, ready, placeholder, waitExpired, failed)
}

@Composable
internal fun MiniPlayerCover(
    cover: String,
    ready: Painter?,
    placeholder: Painter,
    waitExpired: Boolean,
    failed: Boolean = false,
) {
    var shown by remember { mutableStateOf(ready ?: placeholder) }
    LaunchedEffect(cover, ready, placeholder, waitExpired, failed) {
        if (cover.isEmpty() || failed) shown = placeholder
        else if (ready != null) shown = ready
        else if (waitExpired) shown = placeholder
    }
    PlayerCoverCrossfade(updateTransition(shown, label = "MiniPlayerCover"), CoverCrossfadeMs)
}
