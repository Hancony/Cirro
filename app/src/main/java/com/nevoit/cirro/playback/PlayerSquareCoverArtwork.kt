package com.nevoit.cirro.playback

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun rememberPlayerSquareCover(
    cover: String,
    artwork: PlayerStaticCoverArtwork,
    motion: Boolean,
    holdArtwork: State<Boolean>,
    thumbnailSize: Int,
    expanded: PlayerArtwork?,
    placeholder: Painter,
    waitExpired: Boolean,
    thumbnail: PlayerArtwork? = null,
): BitmapPainter? {
    val target = cover.takeIf { it.isNotEmpty() }
    val bitmap = expanded?.takeIf { it.cover == cover }?.bitmap
    val painter = remember(bitmap) { bitmap?.let { BitmapPainter(it.asImageBitmap(), filterQuality = FilterQuality.High) } }
    val smallBitmap = thumbnail?.takeIf { it.cover == cover }?.bitmap
    val smallPainter = remember(smallBitmap) {
        smallBitmap?.let { BitmapPainter(it.asImageBitmap(), filterQuality = FilterQuality.High) }
    }
    var expandedCover by remember(artwork) { mutableStateOf<String?>(null) }
    val holdingArtwork = holdArtwork.value
    LaunchedEffect(painter, expanded, target, holdingArtwork, motion, placeholder, waitExpired, smallPainter) {
        // 退场时保留原图；完全隐藏后才接收新歌封面，供面板和收起动画使用。
        if (holdingArtwork) return@LaunchedEffect
        if (painter != null) {
            artwork.show(painter, opaque = bitmap?.hasAlpha() == false, motion = motion)
            expandedCover = cover
        } else if (expandedCover == null || target == null || expanded?.cover == cover ||
            (waitExpired && expandedCover != cover)
        ) {
            artwork.show(smallPainter ?: placeholder, opaque = smallBitmap?.hasAlpha() != true, motion = motion)
            expandedCover = null
        }
    }
    val thumbnailSource = bitmap?.takeIf { painter === artwork.painter }
    val thumbnail by produceState<BitmapPainter?>(null, thumbnailSource, thumbnailSize) {
        value = null
        val source = thumbnailSource ?: return@produceState
        val bitmap = withContext(Dispatchers.Default) {
            runCatching {
                val readable = if (source.config == Bitmap.Config.HARDWARE) {
                    source.copy(Bitmap.Config.ARGB_8888, false) ?: return@runCatching null
                } else source
                val scale = minOf(1f, thumbnailSize.toFloat() / minOf(readable.width, readable.height))
                readable.scale(
                    (readable.width * scale).toInt().coerceAtLeast(1),
                    (readable.height * scale).toInt().coerceAtLeast(1),
                )
            }.getOrNull()
        }
        value = bitmap?.let { BitmapPainter(it.asImageBitmap(), filterQuality = FilterQuality.High) }
    }
    return thumbnail
}
