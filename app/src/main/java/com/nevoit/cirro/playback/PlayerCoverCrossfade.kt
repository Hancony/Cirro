package com.nevoit.cirro.playback

import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale

/** 换封面时新旧两张大图的交叉时长。 */
internal const val CoverCrossfadeMs = 300

@Composable
internal fun PlayerCoverArtwork(
    artwork: PlayerStaticCoverArtwork,
    expansion: PlayerExpansionState,
    coverLayer: GraphicsLayer,
    small: Boolean,
    thumbnail: Painter?,
) {
    key(artwork.transitionGeneration) {
        val front = artwork.painter
        // Register the transition and its animations in the same composition. The page can
        // otherwise advance the target before the independently composed cover receives it.
        val transition = if (front != null) updateTransition(front, label = "PlayerCover") else null
        Box(Modifier.fillMaxSize().drawWithContent {
            coverLayer.record { this@drawWithContent.drawContent() }
            expansion.targetCoverOpaque = artwork.opaque && transition != null &&
                transition.currentState == transition.targetState && !transition.isRunning
        }) {
            if (small && thumbnail != null && transition != null && !transition.isRunning &&
                transition.currentState == transition.targetState
            ) {
                Image(
                    painter = thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                transition?.let { PlayerCoverCrossfade(it, CoverCrossfadeMs) }
            }
        }
    }
}

@Composable
internal fun PlayerCoverCrossfade(transition: Transition<Painter>, durationMillis: Int) {
    val visible = remember(transition) { mutableStateListOf(transition.currentState) }
    if (transition.currentState == transition.targetState) {
        visible.removeAll { it != transition.targetState }
    }
    if (transition.targetState !in visible) visible.add(transition.targetState)
    // Keep animations registered even on the direct-draw path. Recreating them only after a
    // target change can start both images at zero opacity and expose the background for a frame.
    val images = visible.map { shown ->
        key(shown) {
            shown to transition.animateFloat(
                transitionSpec = { tween(durationMillis) },
                label = "PlayerCoverImageAlpha",
            ) { if (it == shown) 1f else 0f }
        }
    }
    if (transition.currentState == transition.targetState && !transition.isRunning) {
        Image(
            painter = transition.targetState,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    // 两张半透明图用 SrcOver 叠加会露出底色；在独立图层内相加才能保持总不透明度。
    Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        images.forEach { (shown, opacity) ->
            key(shown) {
                Image(
                    painter = shown,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = opacity.value
                        blendMode = BlendMode.Plus
                    },
                )
            }
        }
    }
}
