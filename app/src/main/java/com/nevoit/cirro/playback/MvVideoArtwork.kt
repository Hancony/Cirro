package com.nevoit.cirro.playback

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class MvVideoArtworkState(val layer: GraphicsLayer) {
    var frameSerial by mutableLongStateOf(0L)
    val fullscreen = MvFullscreenState()
}

/** 输出放在常驻层；下层页面休眠和播放页开合都不能销毁它或停止录制画面。 */
@Composable
internal fun MvVideoSource(connection: PlaybackConnection, artwork: MvVideoArtworkState) {
    val video by remember(connection) {
        connection.state.map { it.song?.takeIf(NowPlaying::isMv) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember(connection) {
        connection.state.value.song?.takeIf(NowPlaying::isMv)
    })
    val current = video ?: return
    MvGlowSource(connection.mvGlow, current.id)
    LaunchedEffect(current.id) { artwork.frameSerial = 0L }
    BoxWithConstraints(
        Modifier.fillMaxSize().clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val ratio = current.videoAspectRatio?.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
        // Keep Media3's output buffer and the recorded native view at one size across rotation.
        // The three consumers fit this shared layer independently; resizing the producer races
        // TextureView buffer updates against the effects renderer's output-resolution messages.
        val longSide = remember(current.id) { maxOf(maxWidth, maxHeight) }
        val width = minOf(longSide, longSide * ratio)
        AndroidView(
            factory = { context -> MvVideoTextureView(context, connection, artwork) },
            modifier = Modifier.requiredSize(width, width / ratio).drawWithContent {
                artwork.layer.record { this@drawWithContent.drawContent() }
            },
            onRelease = MvVideoTextureView::release,
        )
    }
}

@Composable
internal fun MvVideoArtwork(
    artwork: MvVideoArtworkState,
    modifier: Modifier = Modifier,
    cover: String? = null,
) {
    val ready by remember(artwork) { derivedStateOf { artwork.frameSerial > 0L } }
    Box(modifier.background(Color.Black).drawBehind {
        if (artwork.frameSerial == 0L) return@drawBehind
        val source = artwork.layer.size
        if (source.width == 0 || source.height == 0) return@drawBehind
        scale(size.width / source.width, size.height / source.height, pivot = Offset.Zero) {
            drawLayer(artwork.layer)
        }
    }) {
        if (!ready && !cover.isNullOrEmpty()) {
            AsyncImage(cover, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
        }
    }
}

internal class MvVideoTextureView(
    context: Context,
    private val connection: PlaybackConnection,
    private val artwork: MvVideoArtworkState,
) : TextureView(context) {
    private var released = false
    private var player: Player? = null
    private var playerListener: SurfaceTextureListener? = null
    private val listener = object : SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
            artwork.frameSerial = 0L
            playerListener?.onSurfaceTextureAvailable(texture, width, height)
        }

        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
            playerListener?.onSurfaceTextureSizeChanged(texture, width, height)
        }

        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
            artwork.frameSerial = 0L
            return playerListener?.onSurfaceTextureDestroyed(texture) ?: true
        }

        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
            playerListener?.onSurfaceTextureUpdated(texture)
            if (!released) artwork.frameSerial++
        }
    }

    init {
        isOpaque = false
        surfaceTextureListener = listener
        connection.attachVideo(this)
    }

    fun bind(player: Player) {
        if (released || this.player === player || !player.isCommandAvailable(Player.COMMAND_SET_VIDEO_SURFACE)) return
        unbind()
        player.setVideoTextureView(this)
        playerListener = surfaceTextureListener.takeUnless { it === listener }
        surfaceTextureListener = listener
        this.player = player
    }

    fun unbind() {
        // Media3 按回调身份清理 Surface，解绑前必须还原它的回调。
        if (surfaceTextureListener === listener) surfaceTextureListener = playerListener
        player?.clearVideoTextureView(this)
        player = null
        playerListener = null
        surfaceTextureListener = listener
    }

    fun release() {
        if (released) return
        released = true
        connection.detachVideo(this)
        unbind()
        artwork.frameSerial = 0L
    }
}
