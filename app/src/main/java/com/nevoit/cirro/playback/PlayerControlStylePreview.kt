package com.nevoit.cirro.playback

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.PlayerControlStyle
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.palette.CoverSeed
import com.nevoit.cirro.playback.pearmesh.PearMeshState
import com.nevoit.cirro.playback.pearmesh.PearMeshSurface
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.core.modifier.drawBackground
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.local.ProvideContentColor
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject

internal data class PlayerControlPreviewData(
    val artwork: Bitmap?,
    val seed: CoverSeed?,
    val isPlaying: Boolean,
    val ready: Boolean,
)

private data class PreviewArtwork(val bitmap: Bitmap?, val seed: CoverSeed?)

@Composable
internal fun rememberPlayerControlPreviewData(): PlayerControlPreviewData {
    val connection = koinInject<PlaybackConnection>()
    val palette = koinInject<CoverPalette>()
    val context = LocalContext.current
    val playback by remember(connection) {
        connection.state.map { it.song?.cover.orEmpty() to it.isPlayingOptimistic }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = remember(connection) {
            connection.state.value.let { it.song?.cover.orEmpty() to it.isPlayingOptimistic }
        },
    )
    val cover = playback.first
    var artwork by remember(context, palette) { mutableStateOf<PreviewArtwork?>(null) }
    LaunchedEffect(context, palette, cover) {
        // Publish image and palette together; keep the previous complete preview during a song change.
        artwork = coroutineScope {
            val image = async { loadPlayerArtwork(context, cover) }
            val seed = async { palette.seed(cover) }
            PreviewArtwork(image.await().bitmap, seed.await())
        }
    }
    return remember(artwork, playback.second) {
        PlayerControlPreviewData(artwork?.bitmap, artwork?.seed, playback.second, artwork != null)
    }
}

@Composable
internal fun PlayerControlStylePreview(
    style: PlayerControlStyle,
    selected: Boolean,
    preview: PlayerControlPreviewData,
    blurEnabled: Boolean,
    onSelect: () -> Unit,
) {
    val colors = MaterialTheme.colors
    val shape = remember { RoundedRectangle(24.dp) }
    val dark = preview.seed?.dark == true || MaterialTheme.darkTheme
    val contentTarget = if (dark) Color.White else Color.Black
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(184.dp)
            .cornerMaskClip(shape)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = DimIndication(color = contentTarget, shape = shape),
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) colors.primary else colors.scrimNormal,
                shape
            ),
    ) {
        val controlScale = (maxWidth / 320.dp).coerceAtMost(1f)
        // Once the first artwork is ready, initialise the real palette without tweening from a fallback.
        key(preview.ready) {
            fun tone(darkTone: Int, lightTone: Int): Color? =
                preview.seed?.primaryTone(if (dark) darkTone else lightTone)?.let(::Color)

            val washTarget = tone(BgToneDark, BgToneLight) ?: colors.pageBackground
            val wash = rememberThemedColor(washTarget, "stylePreviewWash")
            val content = rememberThemedColor(contentTarget, "stylePreviewContent")
            val button = rememberThemedColor(
                tone(ButtonToneDark, ButtonToneLight) ?: colors.cardBackground,
                "stylePreviewButton",
            )
            val buttonIcon = rememberThemedColor(
                tone(ButtonIconToneDark, ButtonIconToneLight) ?: colors.content,
                "stylePreviewButtonIcon",
            )
            val playButton = rememberThemedColor(
                tone(PlayToneDark, PlayToneLight) ?: contentTarget, "stylePreviewPlayButton",
            )
            val playIcon = rememberThemedColor(
                tone(PlayIconToneDark, PlayIconToneLight) ?: if (dark) Color.Black else Color.White,
                "stylePreviewPlayIcon",
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBackground(wash)
            )
            if (preview.artwork != null) {
                val mesh = remember {
                    PearMeshState(
                        behindLyricsProgress = 0f,
                        portraitPresetIndex = LastMeshPreset.portrait,
                        landscapePresetIndex = LastMeshPreset.landscape,
                        scrimAlpha = BackdropScrim,
                        blurEnabled = blurEnabled,
                    ).apply {
                        setBackdropWashColor(washTarget.red, washTarget.green, washTarget.blue)
                        setPlaybackPlaying(preview.isPlaying)
                    }
                }
                SideEffect {
                    mesh.setPlaybackPlaying(preview.isPlaying)
                    mesh.setBlurEnabled(blurEnabled)
                }
                LaunchedEffect(mesh, wash) {
                    snapshotFlow { wash() }.collect { color ->
                        mesh.setBackdropWashColor(color.red, color.green, color.blue)
                    }
                }
                BottomHalfPreviewBackground(mesh, preview.artwork, Modifier.matchParentSize())
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .heightIn(min = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BasicText(
                    text = style.displayName,
                    color = content,
                    style = MaterialTheme.type.body
                )
                if (selected) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .background(colors.primary, shape = CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.checkmark),
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
                    .fillMaxWidth()
                    .height(80.dp),
                contentAlignment = Alignment.Center,
            ) {
                ProvideContentColor(contentTarget) {
                    Box(
                        Modifier
                            .requiredWidth(320.dp)
                            .graphicsLayer {
                                scaleX = controlScale
                                scaleY = controlScale
                            }
                            .clearAndSetSemantics {},
                    ) {
                        when (style) {
                            PlayerControlStyle.Default -> PlayerControls(
                                isPlaying = preview.isPlaying,
                                onTogglePlay = onSelect,
                                onPrevious = onSelect,
                                onNext = onSelect,
                                buttonColor = button,
                                buttonIconColor = buttonIcon,
                                playButtonColor = playButton,
                                playButtonIconColor = playIcon,
                            )

                            PlayerControlStyle.Immersive -> ImmersivePlayerControls(
                                isPlaying = preview.isPlaying,
                                onTogglePlay = onSelect,
                                onPrevious = onSelect,
                                onNext = onSelect,
                                contentColor = playButton,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomHalfPreviewBackground(state: PearMeshState, artwork: Bitmap, modifier: Modifier) {
    Layout(
        modifier = modifier.clipToBounds(),
        content = {
            PearMeshSurface(
                state = state,
                artwork = artwork,
                modifier = Modifier.fillMaxSize(),
                minActiveState = Lifecycle.State.STARTED,
            )
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        // Crop after rendering so PearMesh and its wash retain the full viewport's Y coordinates.
        val background = measurables.single().measure(Constraints.fixed(width, height * 2))
        layout(width, height) { background.place(0, -height) }
    }
}
