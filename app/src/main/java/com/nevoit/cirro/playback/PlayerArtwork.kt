package com.nevoit.cirro.playback

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.playback.vinyl.PreparePlayerVinylArtwork
import com.nevoit.cirro.playback.vinyl.rememberExpandedPlayerVinylPainter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** 只供流体背景和迷你唱片使用，解码成小图后可直接上传给 PearMesh。 */
internal const val PlayerArtworkThumbnailSize = 96
internal const val PlayerVinylLabelSize = 512
internal const val PlayerArtworkWaitTimeoutMs = 1_000L

internal class PlayerArtwork(val cover: String, val bitmap: Bitmap?)

@Composable
internal fun PreparePlayerArtwork(expansion: PlayerExpansionState, connection: PlaybackConnection, vinylEnabled: Boolean) {
    // Artwork belongs to the player, so song changes must still reach it while the underlay sleeps.
    val playback by remember(connection) {
        connection.state.map { it.song?.cover.orEmpty() to it.isPlayingOptimistic }.distinctUntilChanged()
    }.collectAsState(initial = remember(connection) { connection.state.value.let { it.song?.cover.orEmpty() to it.isPlayingOptimistic } })
    val cover = playback.first
    val context = LocalContext.current
    LaunchedEffect(expansion, cover, context) {
        expansion.artwork = null
        expansion.artwork = loadPlayerArtwork(context, cover)
    }
    LaunchedEffect(expansion, cover, context, vinylEnabled) {
        expansion.expandedArtwork = null
        val size = if (vinylEnabled) Size(PlayerVinylLabelSize, PlayerVinylLabelSize) else Size.ORIGINAL
        expansion.expandedArtwork = PlayerArtwork(cover, loadPlayerBitmap(context, cover, size))
    }
    LaunchedEffect(expansion, cover, vinylEnabled) {
        expansion.expandedArtworkExpiredCover = null
        delay(PlayerArtworkWaitTimeoutMs)
        expansion.expandedArtworkExpiredCover = cover
    }
    val palette = koinInject<CoverPalette>()
    val presentation = expansion.palettePresentation
    val currentArtwork by rememberUpdatedState(expansion.artwork)
    // Keep the next opening's theme in sync even when the player and vinyl artwork are hidden.
    LaunchedEffect(expansion, palette, cover) {
        val request = presentation.request(cover, palette.cached(cover))
        val incoming = if (cover.isEmpty()) null else palette.seed(cover)
        currentArtwork?.takeIf { it.cover == cover && it.bitmap == null }?.let {
            presentation.confirmMissingImage(cover)
        }
        presentation.resolve(request, incoming)
    }
    LaunchedEffect(expansion.artwork, presentation.requestedCover) {
        expansion.artwork?.takeIf { it.bitmap == null }?.let {
            presentation.confirmMissingImage(it.cover)
        }
    }
    PreparePlayerVinylArtwork(
        state = expansion.vinylArtwork,
        enabled = vinylEnabled,
        cover = cover,
        artwork = expansion.artwork,
        palette = presentation,
        playing = playback.second,
        sizePx = with(LocalDensity.current) { MiniPlayerCoverSize.roundToPx() }.coerceAtLeast(1),
    )
    // The page is disposed on close. Preparing here keeps its full-size record ready for the
    // next opening instead of restarting every handoff from a black placeholder.
    val expandedVinyl = if (vinylEnabled) rememberExpandedPlayerVinylPainter(
        state = expansion.vinylArtwork,
        cover = cover,
        expandedArtwork = expansion.expandedArtwork,
        sizePx = with(LocalDensity.current) { CoverSideCap.roundToPx() }.coerceAtLeast(1),
        waitExpired = expansion.expandedArtworkExpiredCover == cover,
        thumbnail = expansion.artwork,
    ) else null
    SideEffect { expansion.expandedVinylPainter = expandedVinyl }
}

internal suspend fun loadPlayerArtwork(
    context: Context,
    cover: String,
    sizePx: Int = PlayerArtworkThumbnailSize,
): PlayerArtwork {
    return PlayerArtwork(cover, loadPlayerBitmap(context, cover, Size(sizePx, sizePx), copyForRenderer = true))
}

private suspend fun loadPlayerBitmap(context: Context, cover: String, size: Size, copyForRenderer: Boolean = false): Bitmap? {
    return try {
        val image = if (cover.isEmpty()) null else {
            val result = context.imageLoader.execute(
                ImageRequest.Builder(context)
                    .data(cover)
                    .size(size)
                    // GLUtils.texImage2D cannot upload Coil's hardware bitmaps.
                    .allowHardware(false)
                    .build()
            )
            (result as? SuccessResult)?.image
        }
        withContext(Dispatchers.Default) {
            val bitmap = image?.toBitmap(image.width, image.height)
            // The GL renderer retains images across surface recreation independently of Coil.
            if (copyForRenderer) bitmap?.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w("PlayerArtwork", "Could not prepare player artwork", error)
        null
    }
}
