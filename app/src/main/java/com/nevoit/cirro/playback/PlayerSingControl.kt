package com.nevoit.cirro.playback

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.nevoit.cirro.R
import com.nevoit.cirro.data.SingSettingsStore
import com.nevoit.cirro.playback.sing.SingController
import com.nevoit.cirro.playback.sing.SingState
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.component.Icon
import com.nevoit.material.theme.tokens.Springs
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun PlayerSingControl(
    present: Boolean,
    inputEnabled: Boolean,
    background: ColorProducer,
    tint: ColorProducer,
    modifier: Modifier = Modifier,
) {
    val settings = koinInject<SingSettingsStore>()
    val enabled by settings.enabled.collectAsState()
    val visible = enabled && present
    val opacity = remember { Animatable(0f) }
    var retained by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            retained = true
            opacity.animateTo(1f, tween(220))
        } else {
            opacity.animateTo(0f, tween(160))
            retained = false
        }
    }
    if (!retained) return

    val controller = koinInject<SingController>()
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(state.error) {
        state.error?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    SingControl(
        state = state,
        onActiveChange = controller::setActive,
        onVocalLevelChange = controller::setVocalLevel,
        inputEnabled = inputEnabled && visible,
        background = background,
        tint = tint,
        modifier = modifier.graphicsLayer { alpha = opacity.value },
    )
}

@Composable
internal fun SingControl(
    state: SingState,
    onActiveChange: (Boolean) -> Unit,
    onVocalLevelChange: (Float) -> Unit,
    inputEnabled: Boolean,
    background: ColorProducer,
    tint: ColorProducer,
    modifier: Modifier = Modifier,
) {
    val currentState by rememberUpdatedState(state)
    val changeActive by rememberUpdatedState(onActiveChange)
    var expanded by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragLevel by remember { mutableFloatStateOf(state.vocalLevel) }
    var interaction by remember { mutableStateOf(0) }
    LaunchedEffect(state.active) {
        if (!state.active) expanded = false
    }
    LaunchedEffect(inputEnabled) {
        if (!inputEnabled) expanded = false
    }
    LaunchedEffect(state.active, state.loading, dragging, expanded, interaction) {
        if (state.active && !state.loading && expanded && !dragging) {
            delay(3_000.milliseconds)
            expanded = false
            if (currentState.active && currentState.vocalLevel == 1f) changeActive(false)
        }
    }

    val revealedHeight = animateDpAsState(
        if (expanded && state.active) 128.dp else 40.dp,
        Springs.smooth(300),
        label = "SingRevealedHeight",
    )
    val inversion = animateFloatAsState(
        if (state.active) 1f else 0f,
        Springs.smooth(200),
        label = "SingActiveColor",
    )
    val controlBackground: ColorProducer = remember(background, tint, inversion) {
        ColorProducer { lerp(background(), tint(), inversion.value) }
    }
    val controlTint: ColorProducer = remember(background, tint, inversion) {
        ColorProducer { lerp(tint(), background(), inversion.value) }
    }
    val density = LocalDensity.current
    val travel = with(density) { 128.dp.toPx() }
    val capsule = remember { Capsule() }
    val dragState = rememberDraggableState { delta ->
        dragLevel = (dragLevel - delta / travel).coerceIn(0f, 1f)
        onVocalLevelChange(dragLevel)
    }
    Box(
        modifier = modifier
            .width(40.dp)
            // Keep content and pointer coordinates fixed while revealing the slider from its bottom.
            .height(128.dp)
            .graphicsLayer {
                // Clip hit testing too, so the hidden slider does not intercept lyric gestures.
                shape = SingRevealShape(revealedHeight.value.toPx())
                clip = true
            }
            .cornerMaskClip(
                bounds = { size ->
                    val height = with(density) { revealedHeight.value.toPx() }.coerceIn(0f, size.height)
                    Rect(0f, size.height - height, size.width, size.height)
                },
                shape = { capsule },
            )
            .drawBehind {
                val color = controlBackground()
                val reveal = ((revealedHeight.value - 40.dp) / 88.dp).coerceIn(0f, 1f)
                drawRect(color.copy(alpha = color.alpha * (1f - 0.75f * reveal)))
                if (state.active) {
                    val fillHeight = size.height * state.vocalLevel
                    drawRect(
                        color = color,
                        topLeft = Offset(0f, size.height - fillHeight),
                        size = Size(size.width, fillHeight),
                    )
                }
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                enabled = inputEnabled && state.active,
                onDragStarted = {
                    dragLevel = currentState.vocalLevel
                    dragging = true
                    expanded = true
                },
                onDragStopped = {
                    dragging = false
                    interaction++
                },
            )
            .clickable(enabled = inputEnabled, role = Role.Button) {
                if (!state.active) {
                    expanded = true
                    onActiveChange(true)
                } else if (!expanded) onActiveChange(false)
            }
            .semantics {
                contentDescription = "唱歌"
                stateDescription = when {
                    state.loading -> "正在准备人声分离"
                    state.active -> "已开启，人声 ${(state.vocalLevel * 100).toInt()}%"
                    else -> "已关闭"
                }
                if (state.active) {
                    progressBarRangeInfo = ProgressBarRangeInfo(state.vocalLevel, 0f..1f)
                    setProgress { value ->
                        if (!inputEnabled) false else {
                            onVocalLevelChange(value.coerceIn(0f, 1f))
                            expanded = true
                            interaction++
                            true
                        }
                    }
                }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Icon(
            painter = painterResource(R.drawable.sing_sparkle),
            contentDescription = null,
            tint = controlTint,
            modifier = Modifier
                .padding(bottom = 6.dp)
                .size(28.dp),
        )
    }
}

private data class SingRevealShape(val height: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, size.height - height.coerceIn(0f, size.height), size.width, size.height))
}
