package com.nevoit.cirro.playback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.nevoit.material.core.animation.rememberPressAnimatable
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.core.interaction.pressable
import com.nevoit.material.theme.tokens.Springs

@Composable
internal fun ImmersivePlayerControls(
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onNextHoldChange: ((Boolean) -> Unit)? = null,
    contentColor: ColorProducer,
    modifier: Modifier = Modifier,
    seekButtons: Boolean = false,
) {
    val previousPress = rememberImmersivePress()
    val playPress = rememberImmersivePress()
    val nextPress = rememberImmersivePress()
    val previousMotion = remember { SkipIconMotion() }
    val nextMotion = remember { SkipIconMotion() }
    val previousSeekMotion = rememberMvSeekMotion()
    val nextSeekMotion = rememberMvSeekMotion()
    val scope = rememberCoroutineScope()
    val buttonShape = remember { Capsule() }
    val indication =
        remember(buttonShape) { DimIndication(color = Color.White, shape = buttonShape) }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(80.dp)
                .graphicsLayer {
                    scaleX = previousPress.progress.value
                    scaleY = previousPress.progress.value
                    shape = buttonShape
                    clip = true
                }
                .pressable(
                    interactionSource = previousPress.interactionSource,
                    indication = indication,
                    role = Role.Button,
                    onClick = {
                        if (seekButtons) previousSeekMotion.replay() else previousMotion.play(scope)
                        onPrevious()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (seekButtons) MvSeekSymbol(false, contentColor(), previousSeekMotion, pointSize = 48.dp,
                interactionSource = previousPress.interactionSource) else CanvasSkipIcon(
                forward = false,
                color = contentColor,
                motion = previousMotion,
                modifier = Modifier.size(48.dp),
            )
        }
        HGap(8.dp)
        Box(
            Modifier
                .width(128.dp)
                .height(80.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(80.dp)
                    .graphicsLayer {
                        scaleX = playPress.progress.value
                        scaleY = playPress.progress.value
                        shape = buttonShape
                        clip = true
                    }
                    .pressable(
                        interactionSource = playPress.interactionSource,
                        indication = indication,
                        role = Role.Button,
                        onClick = onTogglePlay,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CanvasPlayPauseIcon(
                    isPlaying = isPlaying,
                    color = contentColor,
                    modifier = Modifier.size(56.dp),
                )
            }
        }
        HGap(8.dp)
        Box(
            Modifier
                .size(80.dp)
                .graphicsLayer {
                    scaleX = nextPress.progress.value
                    scaleY = nextPress.progress.value
                    shape = buttonShape
                    clip = true
                }
                .pressable(
                    interactionSource = nextPress.interactionSource,
                    onLongPressChange = onNextHoldChange,
                    indication = indication,
                    role = Role.Button,
                    onClick = {
                        if (seekButtons) nextSeekMotion.replay() else nextMotion.play(scope)
                        onNext()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (seekButtons) MvSeekSymbol(true, contentColor(), nextSeekMotion, pointSize = 48.dp,
                interactionSource = nextPress.interactionSource) else CanvasSkipIcon(
                forward = true,
                color = contentColor,
                motion = nextMotion,
                modifier = Modifier.size(48.dp),
            )
        }
    }
}

@Composable
private fun rememberImmersivePress() = rememberPressAnimatable(
    atRest = 1f,
    whenPressed = 0.85f,
    onPressSpec = Springs.smooth(400, 0.05, 0.0001f),
    onReleaseSpec = Springs.smooth(400, 0.4, 0.0001f),
    interrupt = true,
    minPressMillis = 150
)
