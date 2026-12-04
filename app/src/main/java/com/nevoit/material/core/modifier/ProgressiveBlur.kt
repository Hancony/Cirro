// Copyright 2024, Christopher Banes and the Haze project contributors
// SPDX-License-Identifier: Apache-2.0

package com.nevoit.material.core.modifier

import android.graphics.Matrix
import android.os.Build
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.Easing
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/** [alpha] mixes the blurred output with the original without changing the Gaussian radius. */
fun Modifier.progressiveTopBlur(
    height: Dp,
    radius: Dp = 32.dp,
    inputScale: BlurInputScale = BlurInputScale.Default,
    easing: Easing = EaseIn,
    enabled: Boolean = true,
    alpha: () -> Float = { 1f },
): Modifier {
    require(height.value.isFinite() && height >= 0.dp)
    require(radius.value.isFinite() && radius >= 0.dp)
    if (!enabled || height == 0.dp || radius == 0.dp || Build.VERSION.SDK_INT < 31) return this
    return drawWithCache {
        val edgeHeight = height.toPx().coerceAtMost(size.height)
        val radiusPx = radius.toPx()
        val scaleFactor = inputScale.resolve(radius)
        // The blur samples below the visible strip; capture those pixels before clipping the output.
        val captureHeight = ceil((edgeHeight + radiusPx).coerceAtMost(size.height))
            .coerceAtMost(size.height)
        val compositeBounds = Rect(0f, 0f, size.width, captureHeight)
        val scaledSize = IntSize(
            ceil(size.width * scaleFactor).toInt().coerceAtLeast(1),
            ceil(captureHeight * scaleFactor).toInt().coerceAtLeast(1),
        )
        val original = obtainGraphicsLayer()
        val blurred = obtainGraphicsLayer()
        val mask = Brush.verticalGradient(
            colors = List(20) { index ->
                Color.Black.copy(alpha = 1f - easing.transform(index / 19f))
            },
            endY = edgeHeight,
        )
        val fadeStart = (edgeHeight - 12.dp.toPx()).coerceAtLeast(0f)
        val edgeFade = Brush.verticalGradient(
            colors = List(20) { index ->
                val fraction = index / 19f
                val smooth = fraction * fraction * (3f - 2f * fraction)
                Color.Black.copy(alpha = 1f - smooth)
            },
            startY = fadeStart,
            endY = edgeHeight,
        )
        val effect = if (Build.VERSION.SDK_INT >= 33) {
            val shader = (mask as ShaderBrush).createShader(size).apply {
                setLocalMatrix(Matrix().apply { setScale(scaleFactor, scaleFactor) })
            }
            progressiveBlurEffect(
                radius = radiusPx * scaleFactor,
                width = scaledSize.width.toFloat(),
                height = scaledSize.height.toFloat(),
                mask = shader,
            )
        } else BlurEffect(radiusPx * scaleFactor, radiusPx * scaleFactor, TileMode.Clamp)
        val maskPaint = Paint()
        val additivePaint = Paint().apply { blendMode = BlendMode.Plus }
        onDrawWithContent {
            val blurAlpha = alpha().coerceIn(0f, 1f)
            if (blurAlpha == 0f || size.width <= 0f || edgeHeight <= 0f) {
                drawContent()
                return@onDrawWithContent
            }
            original.record { this@onDrawWithContent.drawContent() }
            blurred.record(size = scaledSize) {
                scale(scaleFactor, pivot = Offset.Zero) { drawLayer(original) }
            }
            // Android 12 can retain stale nested-layer pixels unless its effect is refreshed.
            blurred.renderEffect = if (Build.VERSION.SDK_INT == 31) {
                BlurEffect(radiusPx * scaleFactor, radiusPx * scaleFactor, TileMode.Clamp)
            } else effect
            if (Build.VERSION.SDK_INT >= 33) {
                clipRect(top = captureHeight) { drawLayer(original) }
                // The split is on a pixel boundary beyond the fade and its sampling margin,
                // where both paths already contain the same original-resolution pixels.
                clipRect(bottom = captureHeight) {
                    drawContext.canvas.saveLayer(compositeBounds, maskPaint)
                    drawLayer(original)
                    drawRect(edgeFade, alpha = blurAlpha, blendMode = BlendMode.DstOut)
                    drawContext.canvas.saveLayer(compositeBounds, additivePaint)
                    scale(1f / scaleFactor, pivot = Offset.Zero) { drawLayer(blurred) }
                    drawRect(edgeFade, alpha = blurAlpha, blendMode = BlendMode.DstIn)
                    drawContext.canvas.restore()
                    drawContext.canvas.restore()
                }
            } else {
                // Android 12 has no runtime shaders; Haze uses masked platform blur for scaled input.
                drawLayer(original)
                clipRect(bottom = edgeHeight) {
                    drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, edgeHeight), maskPaint)
                    scale(1f / scaleFactor, pivot = Offset.Zero) { drawLayer(blurred) }
                    drawRect(mask, blendMode = BlendMode.DstIn)
                    drawRect(edgeFade, alpha = blurAlpha, blendMode = BlendMode.DstIn)
                    drawContext.canvas.restore()
                }
            }
        }
    }
}
