package com.nevoit.cirro.playback.vinyl

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.nevoit.cirro.playback.PlayerArtwork
import com.nevoit.cirro.playback.PlayerPalettePresentation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val LabelFraction = 0.37f

internal class VinylAppearance(val cover: String, val match: VinylMatch?, val color: Int?)

private data class VinylTextureKey(
    val file: String,
    val sizePx: Int,
    val color: Int,
    val adjustment: VinylAdjustment,
)

private val tintedTextures = object : LruCache<VinylTextureKey, ImageBitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: VinylTextureKey, value: ImageBitmap): Int = value.width * value.height * 4
}

@Composable
internal fun PreparePlayerVinylArtwork(
    state: PlayerVinylArtworkState,
    enabled: Boolean,
    cover: String,
    artwork: PlayerArtwork?,
    palette: PlayerPalettePresentation,
    playing: Boolean,
    sizePx: Int,
) {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resolvedCover = palette.resolvedCover
    val seed = palette.resolvedSeed
    LaunchedEffect(context, state, enabled, cover, resolvedCover, seed) {
        if (!enabled || cover.isEmpty() || resolvedCover != cover) return@LaunchedEffect
        val match = try {
            withContext(Dispatchers.Default) {
                val catalog = VinylCatalog.load(context)
                if (seed == null) {
                    VinylMatch(catalog.first { it.file == "obsidian-black.webp" }, VinylAdjustment(0f, 0f, 0f))
                } else {
                    VinylMatcher.match(
                        seed.quantizedColors.ifEmpty { mapOf(seed.seed to 1) },
                        catalog,
                        primaryColor = seed.seed,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("PlayerVinyl", "Could not match vinyl artwork", error)
            null
        }
        state.appearance = VinylAppearance(cover, match, seed?.seed)
    }

    val appearance = state.appearance?.takeIf { it.cover == cover }
    val thumbnail = artwork?.takeIf { it.cover == cover }
    LaunchedEffect(context, state, enabled, cover, sizePx, thumbnail, appearance) {
        val request = state.request(cover)
        if (!enabled) return@LaunchedEffect
        if (cover.isEmpty()) {
            state.publish(request, cover, PlayerVinylPlaceholderPainter(state.rotation))
            return@LaunchedEffect
        }
        if (thumbnail == null) return@LaunchedEffect
        val bitmap = thumbnail.bitmap
        if (bitmap == null) {
            state.publish(request, cover, PlayerVinylPlaceholderPainter(state.rotation))
            return@LaunchedEffect
        }
        if (appearance == null) return@LaunchedEffect
        val labelPainter = BitmapPainter(bitmap.asImageBitmap(), filterQuality = FilterQuality.High)
        state.publish(request, cover, prepareVinylPainter(context, state, appearance, labelPainter, sizePx))
    }
    LaunchedEffect(state, enabled, playing, lifecycle) {
        if (!enabled || !playing || !lifecycle.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        var previous: Long? = null
        while (isActive) {
            withFrameNanos { now ->
                previous?.let {
                    state.rotation.floatValue =
                        (state.rotation.floatValue + (now - it) / 1_000_000_000f * 18f) % 360f
                }
                previous = now
            }
        }
    }
}

@Composable
internal fun rememberExpandedPlayerVinylPainter(
    state: PlayerVinylArtworkState,
    cover: String,
    expandedArtwork: PlayerArtwork?,
    sizePx: Int,
    waitExpired: Boolean,
    thumbnail: PlayerArtwork? = null,
): Painter {
    val context = LocalContext.current.applicationContext
    val appearance = state.appearance?.takeIf { it.cover == cover }
    val bitmap = expandedArtwork?.takeIf { it.cover == cover }?.bitmap
    val texture by produceState<Pair<VinylAppearance, ImageBitmap?>?>(null, context, appearance, sizePx) {
        if (appearance != null) value = appearance to prepareVinylTexture(context, appearance, sizePx)
    }
    val prepared = texture?.takeIf { it.first === appearance }
    val smallBitmap = thumbnail?.takeIf { it.cover == cover }?.bitmap
    val fallback = remember(state, prepared, smallBitmap) {
        val label = smallBitmap?.let { BitmapPainter(it.asImageBitmap(), filterQuality = FilterQuality.High) }
        vinylPainter(state, prepared?.second, label)
    }
    val prepare: suspend (VinylAppearance, Int) -> Painter? = remember(state, bitmap, prepared) {
        { _, _ ->
            if (bitmap == null || prepared == null) null else {
                val label = BitmapPainter(bitmap.asImageBitmap(), filterQuality = FilterQuality.High)
                vinylPainter(state, prepared.second, label)
            }
        }
    }
    val missingImage = cover.isEmpty() || expandedArtwork?.let { it.cover == cover && it.bitmap == null } == true
    return rememberRetainedVinylPainter(appearance, sizePx, fallback, missingImage, prepare, waitExpired)
}

@Composable
internal fun rememberRetainedVinylPainter(
    appearance: VinylAppearance?,
    sizePx: Int,
    fallback: Painter,
    missingImage: Boolean,
    prepare: suspend (VinylAppearance, Int) -> Painter?,
    waitExpired: Boolean = false,
): Painter {
    val expanded by produceState<Pair<VinylAppearance, Painter>?>(null, appearance, sizePx, prepare, missingImage, waitExpired) {
        if (missingImage) value = null else {
            if (waitExpired && value?.first !== appearance) value = null
            if (appearance != null) prepare(appearance, sizePx)?.let { value = appearance to it }
        }
    }
    // A newly published mini-player thumbnail must never replace an already prepared large record.
    // Retain it only while the next full-size result is pending and its waiting deadline has not passed.
    return if (missingImage) fallback else expanded
        ?.takeIf { it.first === appearance || !waitExpired }?.second ?: fallback
}

private suspend fun prepareVinylPainter(
    context: Context,
    state: PlayerVinylArtworkState,
    appearance: VinylAppearance,
    label: Painter?,
    sizePx: Int,
): Painter {
    return vinylPainter(state, prepareVinylTexture(context, appearance, sizePx), label)
}

private fun vinylPainter(state: PlayerVinylArtworkState, texture: ImageBitmap?, label: Painter?): Painter =
    if (texture == null) PlayerVinylPlaceholderPainter(state.rotation, label)
    else PlayerVinylPainter(texture, label, state.rotation)

private suspend fun prepareVinylTexture(context: Context, appearance: VinylAppearance, sizePx: Int): ImageBitmap? {
    return try {
        appearance.match?.let { loadVinylTexture(context, it, appearance.color, sizePx) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w("PlayerVinyl", "Could not prepare vinyl texture", error)
        null
    }
}

private suspend fun loadVinylTexture(
    context: Context,
    match: VinylMatch,
    color: Int?,
    sizePx: Int,
): ImageBitmap? {
    val file = match.record.file
    val key = color?.takeUnless { match.record.monochrome }?.let {
        VinylTextureKey(file, sizePx, it, match.adjustment)
    }
    key?.let { tintedTextures.get(it) }?.let { return it }
    val result = context.imageLoader.execute(
        ImageRequest.Builder(context)
            .data("file:///android_asset/vinyl/$file")
            .size(sizePx)
            .precision(Precision.EXACT)
            .allowHardware(false)
            .build(),
    ) as? SuccessResult ?: return null
    return withContext(Dispatchers.Default) {
        val decoded = result.image.toBitmap()
        // A decoder can round to a sampling boundary. Tint only the pixels we can display.
        val side = sizePx.coerceAtMost(minOf(decoded.width, decoded.height))
        val texture = if (decoded.width == side && decoded.height == side) decoded else decoded.scale(side, side)
        if (key == null) return@withContext texture.asImageBitmap()
        tintedTextures.get(key)?.let { return@withContext it }
        val pixels = IntArray(side * side)
        texture.getPixels(pixels, 0, side, 0, 0, side, side)
        VinylTint.apply(pixels, key.color, key.adjustment)
        Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap().also {
            tintedTextures.put(key, it)
        }
    }
}

@Composable
internal fun rememberPlayerVinylPlaceholderPainter(state: PlayerVinylArtworkState): Painter =
    remember(state) { PlayerVinylPlaceholderPainter(state.rotation) }

internal class PlayerVinylPainter(
    private val image: ImageBitmap,
    private val label: Painter?,
    private val rotation: State<Float>,
) : Painter() {
    override val intrinsicSize = Size(image.width.toFloat(), image.height.toFloat())
    private val labelClip = Path()

    override fun DrawScope.onDraw() {
        val side = size.minDimension
        val origin = Offset((size.width - side) / 2f, (size.height - side) / 2f)
        rotate(rotation.value, pivot = center) {
            drawImage(
                image,
                dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                dstSize = IntSize(side.roundToInt(), side.roundToInt()),
                filterQuality = FilterQuality.High,
            )
            drawVinylLabel(label, labelClip, side)
        }
    }
}

private class PlayerVinylPlaceholderPainter(
    private val rotation: State<Float>,
    private val label: Painter? = null,
) : Painter() {
    override val intrinsicSize = Size(640f, 640f)
    private val labelClip = Path()

    override fun DrawScope.onDraw() {
        val side = size.minDimension
        rotate(rotation.value, pivot = center) {
            drawCircle(Color(0xFF171717), radius = side / 2f)
            drawVinylLabel(label, labelClip, side)
        }
    }
}

private fun DrawScope.drawVinylLabel(label: Painter?, clip: Path, side: Float) {
    // The supplied textures have a large transparent label cutout, not a spindle-sized hole.
    val labelSide = side * LabelFraction
    val origin = center - Offset(labelSide / 2f, labelSide / 2f)
    clip.reset()
    clip.addOval(Rect(origin, Size(labelSide, labelSide)))
    clipPath(clip) {
        drawCircle(if (label == null) Color(0xFF555555) else Color.Black, radius = labelSide / 2f)
        if (label != null) {
            val intrinsic = label.intrinsicSize
            val ratio = if (intrinsic.width.isFinite() && intrinsic.height.isFinite() &&
                intrinsic.width > 0f && intrinsic.height > 0f
            ) intrinsic.width / intrinsic.height else 1f
            val labelSize = if (ratio >= 1f) Size(labelSide * ratio, labelSide) else Size(
                labelSide,
                labelSide / ratio
            )
            translate(center.x - labelSize.width / 2f, center.y - labelSize.height / 2f) {
                with(label) { draw(labelSize) }
            }
        }
    }
    drawCircle(
        Color.Black.copy(alpha = 0.25f),
        radius = labelSide / 2f,
        style = Stroke(side * 0.002f)
    )
}
