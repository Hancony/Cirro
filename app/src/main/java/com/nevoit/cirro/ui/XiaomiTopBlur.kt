package com.nevoit.cirro.ui

import android.os.Build
import android.util.Log
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevoit.cirro.data.UiSettingsStore
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.theme.MaterialTheme
import org.koin.compose.koinInject
import kotlin.math.ceil
import kotlin.math.roundToInt

@ChecksSdkIntAtLeast(api = 33)
internal fun isListTopBlurSupported(): Boolean = Build.VERSION.SDK_INT >= 33

private fun isXiaomiDevice(): Boolean = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

internal enum class ListBlurAlgorithm { HyperOS, HyperOSLowRes, HyperOSPrefiltered, QuartzCore }

@Composable
internal fun Modifier.xiaomiListTopBlur(
    shadeHeight: Dp? = null,
    background: ColorProducer? = null,
    enabled: Boolean? = null,
    progress: () -> Float,
): Modifier {
    if (!isListTopBlurSupported() || !isXiaomiDevice()) return this
    val blurEnabled = enabled ?: koinInject<UiSettingsStore>().listBlurEnabled.collectAsStateWithLifecycle().value
    if (!blurEnabled) return this
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    return listTopBlur(
        height = statusBarHeight + (shadeHeight?.minus(24.dp) ?: 72.dp),
        radius = if (shadeHeight == null) 4.dp else 8.dp,
        background = background ?: rememberColorProducer(MaterialTheme.colors.pageBackground),
        progress = progress,
    )
}

internal fun Modifier.listTopBlur(
    height: Dp,
    radius: Dp,
    background: ColorProducer,
    enabled: Boolean = true,
    algorithm: ListBlurAlgorithm = if (isXiaomiDevice()) {
        ListBlurAlgorithm.HyperOSPrefiltered
    } else {
        ListBlurAlgorithm.HyperOS
    },
    failOnShaderError: Boolean = false,
    lowResolutionMinRadius: Dp = 0.dp,
    prefilterAtHalfResolution: Boolean = true,
    progress: () -> Float = { 1f },
): Modifier {
    if (!enabled || !isListTopBlurSupported()) return this
    return drawWithCache {
        val widthPx = size.width.roundToInt()
        val heightPx = height.roundToPx().coerceAtMost(size.height.roundToInt())
        if (widthPx <= 0 || heightPx <= 0) return@drawWithCache onDrawWithContent { drawContent() }

        val stripBottom = heightPx.toFloat()
        val prefilter = algorithm == ListBlurAlgorithm.HyperOSPrefiltered
        val lowResolution = prefilter || algorithm == ListBlurAlgorithm.HyperOSLowRes
        val halfResolution = prefilter && prefilterAtHalfResolution
        val inputScale = when {
            halfResolution -> 0.5f
            lowResolution -> 1f / 3f
            else -> 1f
        }
        val stripSize = IntSize(
            ceil(widthPx * inputScale).toInt(),
            ceil(heightPx * inputScale).toInt(),
        )
        val maxRadius = radius.toPx() * inputScale
        val gradient = ListGradientBlur(
            stripSize.width,
            stripSize.height,
            algorithm,
            gradientHeight = stripBottom * inputScale,
            minRadius = lowResolutionMinRadius.toPx() * inputScale,
            fadeHeight = 12.dp.toPx() * inputScale,
        )
        val list = obtainGraphicsLayer()
        val top = obtainGraphicsLayer().apply { clip = true }
        val sourceSize = IntSize(widthPx, heightPx)
        val prefiltered = if (prefilter) obtainGraphicsLayer().apply { clip = true } else null
        var appliedRadius = 0f
        var effectFailed = false

        onDrawWithContent {
            val radiusPx = maxRadius * progress().coerceIn(0f, 1f)
            if (effectFailed || radiusPx <= 0f || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                drawContent()
                return@onDrawWithContent
            }
            if (appliedRadius != radiusPx) {
                top.renderEffect = try {
                    if (prefiltered != null && prefiltered.renderEffect == null) {
                        prefiltered.renderEffect =
                            listBlurBoxPrefilter(widthPx, heightPx, halfResolution).asComposeRenderEffect()
                    }
                    gradient.create(radiusPx)?.asComposeRenderEffect()
                } catch (error: IllegalArgumentException) {
                    if (failOnShaderError) throw error
                    effectFailed = true
                    Log.w("XiaomiTopBlur", "Could not build the list blur effect", error)
                    null
                }
                appliedRadius = radiusPx
            }
            if (top.renderEffect == null) {
                drawContent()
                return@onDrawWithContent
            }

            list.record { this@onDrawWithContent.drawContent() }
            prefiltered?.record(size = sourceSize) {
                drawRect(background())
                drawLayer(list)
            }
            top.record(size = stripSize) {
                // Keep the filter input local to the list when its parent is scaled or faded.
                drawRect(background())
                if (lowResolution) {
                    scale(inputScale, pivot = Offset.Zero) { drawLayer(prefiltered ?: list) }
                } else {
                    clipRect(bottom = stripBottom) { drawLayer(list) }
                }
            }
            if (lowResolution) {
                drawLayer(list)
                clipRect(bottom = stripBottom) {
                    scale(1f / inputScale, pivot = Offset.Zero) { drawLayer(top) }
                }
            } else {
                clipRect(top = stripBottom) { drawLayer(list) }
                drawLayer(top)
            }
        }
    }
}
