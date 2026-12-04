package com.nevoit.cirro.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.ColorUtils
import coil3.ImageLoader
import coil3.asImage
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Scale
import coil3.size.Size
import coil3.size.pxOrElse
import coil3.toBitmap
import com.materialkolor.hct.Hct
import com.nevoit.cirro.data.coverSideFor
import com.nevoit.cirro.palette.coverSeedFromBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val CoverStartFraction = 0.25f
private const val CoverTone = 50.0

internal data class SearchBrowseCoverModel(val cover: String) {
    class CacheKey : Keyer<SearchBrowseCoverModel> {
        override fun key(data: SearchBrowseCoverModel, options: Options): String =
            "search-browse-cover:hsl-hs:tone=$CoverTone:${searchBrowseCoverSide(options.size)}:${data.cover}"
    }

    class Factory : Fetcher.Factory<SearchBrowseCoverModel> {
        override fun create(
            data: SearchBrowseCoverModel,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher =
            Fetcher {
                val side = searchBrowseCoverSide(options.size)
                val sourceTarget = (side * 2f * (1f - CoverStartFraction)).roundToInt()
                val sourceSide = coverSideFor(Size(sourceTarget, sourceTarget))
                val result = imageLoader.execute(
                    ImageRequest.Builder(options.context)
                        .data(data.cover)
                        .size(sourceSide)
                        .scale(Scale.FILL)
                        .allowHardware(false)
                        .memoryCachePolicy(options.memoryCachePolicy)
                        .diskCachePolicy(options.diskCachePolicy)
                        .networkCachePolicy(options.networkCachePolicy)
                        .build(),
                )
                if (result is ErrorResult) throw result.throwable
                result as SuccessResult
                val output = withContext(Dispatchers.Default) {
                    val source = result.image.toBitmap(result.image.width, result.image.height)
                    renderSearchBrowseCover(source, side)
                }
                ImageFetchResult(output.asImage(), isSampled = true, dataSource = result.dataSource)
            }
    }
}

internal fun searchBrowseCoverSide(size: Size): Int {
    val target = maxOf(
        (size.width.pxOrElse { 0 } + 1) / 2,
        size.height.pxOrElse { 0 },
    )
    return coverSideFor(if (target > 0) Size(target, target) else Size.ORIGINAL)
}

internal fun searchBrowseCoverAlpha(position: Float): Int {
    val t = position.coerceIn(0f, 1f)
    return ((1f - t * t * (3f - 2f * t)) * 255f).roundToInt()
}

internal fun renderSearchBrowseCover(source: Bitmap, side: Int): Bitmap {
    val seed = Hct.fromInt(coverSeedFromBitmap(source)?.seed ?: Color.DKGRAY)
    val color = Hct.from(seed.hue, seed.chroma, CoverTone).toInt()
    val output = createBitmap(side * 2, side)
    val canvas = Canvas(output)
    canvas.drawColor(color)
    val left = (output.width * CoverStartFraction).roundToInt()
    val destination = Rect(left, 0, output.width, side)
    val scale = maxOf(destination.width().toFloat() / source.width, side.toFloat() / source.height)
    val drawnWidth = source.width * scale
    val drawnHeight = source.height * scale
    val imageLeft = left + (destination.width() - drawnWidth) / 2f
    val imageTop = (side - drawnHeight) / 2f
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    canvas.withClip(destination) {
        drawBitmap(
            source,
            null,
            RectF(imageLeft, imageTop, imageLeft + drawnWidth, imageTop + drawnHeight),
            paint,
        )
    }
    val targetHsl = FloatArray(3)
    ColorUtils.colorToHSL(color, targetHsl)
    val pixelHsl = FloatArray(3)
    val pixels = IntArray(destination.width() * side)
    output.getPixels(pixels, 0, destination.width(), left, 0, destination.width(), side)
    for (index in pixels.indices) {
        val pixel = pixels[index]
        ColorUtils.colorToHSL(pixel, pixelHsl)
        pixelHsl[0] = targetHsl[0]
        pixelHsl[1] = targetHsl[1]
        pixels[index] = (ColorUtils.HSLToColor(pixelHsl) and 0x00FFFFFF) or (pixel and -0x1000000)
    }
    output.setPixels(pixels, 0, destination.width(), left, 0, destination.width(), side)
    // One alpha per output column preserves smoothstep on every supported Android version.
    val gradientWidth = destination.width()
    val gradient = Bitmap.createBitmap(IntArray(gradientWidth) { x ->
        val alpha =
            searchBrowseCoverAlpha(if (gradientWidth > 1) x.toFloat() / (gradientWidth - 1) else 1f)
        (color and 0x00FFFFFF) or (alpha shl 24)
    }, gradientWidth, 1, Bitmap.Config.ARGB_8888)
    try {
        canvas.drawBitmap(gradient, null, destination, paint)
    } finally {
        gradient.recycle()
    }
    return output
}

@Composable
internal fun rememberSearchBrowseCoverRequest(cover: String): ImageRequest? {
    val context = LocalContext.current
    return remember(context, cover) {
        cover.takeIf { it.isNotBlank() }?.let {
            ImageRequest.Builder(context).data(SearchBrowseCoverModel(it)).crossfade(true).build()
        }
    }
}
