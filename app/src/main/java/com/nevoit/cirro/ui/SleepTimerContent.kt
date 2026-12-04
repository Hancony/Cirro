package com.nevoit.cirro.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.nevoit.cirro.R
import com.nevoit.cirro.playback.SleepTimer
import com.nevoit.kinetic.layout.KineticLazyRow
import com.nevoit.kinetic.layout.overscroll.rememberOffsetOverscrollEffect
import com.nevoit.kinetic.layout.snap.rememberKineticSnapFlingBehavior
import com.nevoit.material.core.component.BottomPopupMenuScope
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.VGap
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.sfcompose.symbols.SFSymbol
import com.nevoit.sfcompose.symbols.SFSymbols
import com.nevoit.sfcompose.symbols.SymbolScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val TimerFontFamily = FontFamily(Font(R.font.inter_light, FontWeight.Light))

@Composable
internal fun BottomPopupMenuScope.SleepTimerContent(timer: SleepTimer) {
    val deadline by timer.deadline.collectAsState()
    var remaining by remember(deadline) {
        mutableLongStateOf(deadline?.let(timer::remainingMillis) ?: 0L)
    }
    LaunchedEffect(deadline) {
        val target = deadline ?: return@LaunchedEffect
        do {
            remaining = timer.remainingMillis(target)
            delay(1_000L)
        } while (remaining > 0L)
    }
    val initialMinutes = remember {
        deadline?.let { ((timer.remainingMillis(it) + 59_999L) / 60_000L).toInt() } ?: 30
    }
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = initialMinutes)
    val overscroll = rememberOffsetOverscrollEffect(scroll)
    val snapFling = rememberKineticSnapFlingBehavior(scroll)
    val minutes by remember(scroll) {
        derivedStateOf {
            val info = scroll.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - center) }?.index
                ?: initialMinutes
        }
    }
    val coroutineScope = rememberCoroutineScope()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 16.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val seconds = if (deadline == null) minutes * 60L else (remaining + 999L) / 1_000L
            val time = remember(seconds) {
                val formatted = if (seconds < 3_600L) {
                    String.format(Locale.ROOT, "%02d∶%02d", seconds / 60L, seconds % 60L)
                } else {
                    String.format(
                        Locale.ROOT,
                        "%02d∶%02d∶%02d",
                        seconds / 3_600L,
                        seconds / 60L % 60L,
                        seconds % 60L
                    )
                }
                buildAnnotatedString {
                    for (character in formatted) {
                        if (character in '0'..'9') {
                            withStyle(SpanStyle(fontFeatureSettings = "tnum")) { append(character) }
                        } else append(character)
                    }
                }
            }
            BasicText(
                text = time,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.type.largeTitle.copy(
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Light,
                    fontFamily = TimerFontFamily,
                    fontFeatureSettings = "'tnum' 0",
                ),
                color = contentColor,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 44.sp),
            )
            HGap()
            TimerAction(
                text = if (deadline == null) "开始计时" else "取消计时",
                color = actionContentColor,
                background = actionContainerColor,
                enabled = deadline != null || minutes > 0,
            ) {
                if (deadline == null) timer.start(minutes) else timer.cancel()
            }
        }
        VGap(24.dp)
        val textMeasurer = rememberTextMeasurer()
        val labelStyle = MaterialTheme.type.footnote
        val labels = remember(textMeasurer, labelStyle) {
            (0..SleepTimer.MaxMinutes step 5).associateWith {
                textMeasurer.measure(it.toString(), labelStyle)
            }
        }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "定时关闭时长"
                    stateDescription = "$minutes 分钟"
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        minutes.toFloat(),
                        0f..SleepTimer.MaxMinutes.toFloat(),
                        SleepTimer.MaxMinutes - 1
                    )
                    setProgress { value ->
                        val target = value.roundToInt().coerceIn(0, SleepTimer.MaxMinutes)
                        coroutineScope.launch { scroll.animateScrollToItem(target) }
                        true
                    }
                },
        ) {
            val tickWidth = 12.dp
            val edgePadding = (maxWidth - tickWidth) / 2
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.horizontalGradient(
                                    0f to Color.Transparent, 0.4f to Color.Black,
                                    0.6f to Color.Black, 1f to Color.Transparent,
                                    startX = 12.dp.toPx(),
                                    endX = size.width - 12.dp.toPx(),
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) {
                    KineticLazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp),
                        state = scroll,
                        contentPadding = PaddingValues(horizontal = edgePadding),
                        flingBehavior = snapFling,
                        overscrollEffect = overscroll,
                        scrollIndicator = null,
                    ) {
                        items(SleepTimer.MaxMinutes + 1, key = { it }) { minute ->
                            val alpha by animateFloatAsState(
                                targetValue = if (minute <= minutes) 0.9f else 0.25f,
                                animationSpec = if (minute <= minutes) tween(100) else tween(150),
                                label = "Sleep timer tick alpha",
                            )
                            Canvas(
                                Modifier
                                    .width(tickWidth)
                                    .height(96.dp)
                            ) {
                                val x = size.width / 2f
                                val base = contentColor()
                                drawLine(
                                    base.copy(alpha = base.alpha * alpha),
                                    Offset(x, 30.dp.toPx()),
                                    Offset(x, 82.dp.toPx()),
                                    strokeWidth = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                labels[minute]?.let { layout ->
                                    drawText(
                                        layout,
                                        contentVariantColor(),
                                        Offset(x - layout.size.width / 2f, 0f)
                                    )
                                }
                            }
                        }
                    }
                }
                SFSymbol(
                    symbol = SFSymbols.Triangle.Fill,
                    pointSize = 12.dp,
                    contentDescription = null,
                    tint = contentVariantColor(),
                    modifier = Modifier
                        .graphicsLayer { translationY = -8.dp.toPx() },
                    scale = SymbolScale.Small,
                )
            }
        }
    }
}

@Composable
private fun TimerAction(
    text: String,
    color: ColorProducer,
    background: ColorProducer,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(Capsule())
            .drawBehind { drawRect(background().let { it.copy(alpha = it.alpha * if (enabled) 1f else 0.4f) }) }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        BasicText(text, style = MaterialTheme.type.subHeadlineEmphasized, color = color)
    }
}
