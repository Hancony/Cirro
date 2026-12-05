package com.nevoit.material.clip

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Rect
import com.kyant.shapes.RoundedRectangularShape
import org.intellij.lang.annotations.Language
import kotlin.math.ceil
import kotlin.math.roundToInt

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class GpuCornerCoverage private constructor(private val shader: RuntimeShader) {

    private val paint = Paint().apply { blendMode = BlendMode.DST_OUT }

    fun draw(canvas: Canvas, bounds: Rect, corners: RoundedRectangularShape.Corners) {
        drawCorner(
            canvas,
            bounds,
            corners.topLeft,
            corners.topRight,
            corners.bottomLeft,
            false,
            false
        )
        drawCorner(
            canvas,
            bounds,
            corners.topRight,
            corners.topLeft,
            corners.bottomRight,
            true,
            false
        )
        drawCorner(
            canvas,
            bounds,
            corners.bottomRight,
            corners.bottomLeft,
            corners.topRight,
            true,
            true
        )
        drawCorner(
            canvas,
            bounds,
            corners.bottomLeft,
            corners.bottomRight,
            corners.topLeft,
            false,
            true
        )
    }

    private fun drawCorner(
        canvas: Canvas,
        bounds: Rect,
        radiusPx: Float,
        adjacentX: Float,
        adjacentY: Float,
        mirrorX: Boolean,
        mirrorY: Boolean,
    ) {
        val radiusKey = (radiusPx * CornerMaskRadiusSteps).roundToInt()
        if (radiusKey <= 0) return

        val radius = radiusKey.toFloat() / CornerMaskRadiusSteps
        val smoothX = CornerMaskGeometry.smoothing(
            CornerMaskGeometry.smoothingKey(
                bounds.width,
                radiusPx,
                adjacentX
            )
        )
        val smoothY = CornerMaskGeometry.smoothing(
            CornerMaskGeometry.smoothingKey(
                bounds.height,
                radiusPx,
                adjacentY
            )
        )
        val width = ceil(radius * (1f + 0.5f * smoothX) + CornerMaskPadding + 1f)
        val height = ceil(radius * (1f + 0.5f * smoothY) + CornerMaskPadding + 1f)
        shader.setFloatUniform("profile", radius, 1f - smoothX, 1f - smoothY)
        paint.shader = shader

        val saveCount = canvas.save()
        try {
            canvas.translate(
                if (mirrorX) bounds.right else bounds.left,
                if (mirrorY) bounds.bottom else bounds.top
            )
            canvas.scale(if (mirrorX) -1f else 1f, if (mirrorY) -1f else 1f)
            canvas.translate(-CornerMaskPadding, -CornerMaskPadding)
            canvas.drawRect(0f, 0f, width, height, paint)
        } finally {
            canvas.restoreToCount(saveCount)
        }
    }

    companion object {
        fun createOrNull(): GpuCornerCoverage? = try {
            GpuCornerCoverage(RuntimeShader(CornerCoverageAgsl).apply {
                setFloatUniform("padding", CornerMaskPadding)
            })
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

// Adapted from generic/smooth-corners-module/shaders/smooth.sksl.
@Language("AGSL")
private const val CornerCoverageAgsl = """
uniform float3 profile;
uniform float padding;

// Each float3 carries a field value and its two local-coordinate derivatives.
float3 product(float3 a, float3 b) {
    return float3(a.x * b.x, a.yz * b.x + b.yz * a.x);
}

float3 quotient(float3 a, float3 b) {
    return float3(a.x / b.x, (a.yz * b.x - b.yz * a.x) / (b.x * b.x));
}

float3 lower(float3 a, float3 b) { return a.x < b.x ? a : b; }
float3 upper(float3 a, float3 b) { return a.x > b.x ? a : b; }

float3 norm(float3 a, float3 b) {
    float value = length(float2(a.x, b.x));
    return float3(value, value > 0.00000001 ? (a.x * a.yz + b.x * b.yz) / value : float2(0));
}

float3 pinned(float3 a) {
    return a.x <= 0.0 ? float3(0) : (a.x >= 1.0 ? float3(1, 0, 0) : a);
}

float3 smoothPin(float3 a) {
    if (a.x <= 0.0) return float3(0);
    if (a.x >= 1.0) return float3(1, 0, 0);
    const float band = 0.02;
    bool invert = a.x > 0.5;
    float3 q = invert ? float3(1, 0, 0) - a : a;
    if (q.x < band) {
        float3 u = q / band;
        q = band * product(product(product(u, u), u), product(u, 3.0 * u - float3(8, 0, 0)) + float3(6, 0, 0));
    }
    return invert ? float3(1, 0, 0) - q : q;
}

float cornerDistance(float2 point, float radius, float2 blend) {
    float3 x = float3(point.x / radius, 1.0 / radius, 0);
    float3 y = float3(point.y / radius, 0, 1.0 / radius);
    if (blend.x == 1.0 && blend.y == 1.0) {
        float3 circle = norm(x - float3(1, 0, 0), y - float3(1, 0, 0)) - float3(1, 0, 0);
        float gradient = length(circle.yz);
        return gradient > 0.00000001 ? circle.x / gradient : -1.0e20;
    }

    float3 zx = upper(float3(0), float3(1, 0, 0) - x / 1.5);
    float3 zy = upper(float3(0), float3(1, 0, 0) - y / 1.5);
    float3 radial = norm(zx, zy);
    float3 hi = upper(zx, zy);
    float3 lo = lower(zx, zy);
    float3 t = hi.x > 0.0 ? quotient(lo, hi) : float3(0);
    float3 poly = float3(0.82549540008631883, 0, 0);
    poly = product(poly, t) - float3(3.2748240372602981, 0, 0);
    poly = product(poly, t) + float3(4.4938311583485131, 0, 0);
    poly = product(poly, t) - float3(1.9503471118086491, 0, 0);
    poly = product(poly, t) - float3(0.47286158260228794, 0, 0);
    poly = product(poly, t) - float3(1.6904921906757409e-10, 0, 0);
    poly = product(poly, t) + float3(0.5, 0, 0);
    float3 smooth = radial + float3(1, 0, 0) - quotient(float3(1, 0, 0),
        float3(1, 0, 0) - product(product(product(t, t), pinned(radial)), poly));

    float3 mixed = smooth;
    if (blend.x != 0.0 || blend.y != 0.0) {
        float3 circular = norm(upper(float3(0), zx * 1.5 - float3(0.5, 0, 0)),
            upper(float3(0), zy * 1.5 - float3(0.5, 0, 0))) / 1.5 + float3(1.0 / 3.0, 0, 0);
        float3 weight = float3(blend.x, 0, 0);
        if (blend.x != blend.y) {
            float3 angular = zx.x + zy.x > 0.0 ? quotient(zx - zy, zx + zy) : float3(0);
            float3 softAbs = quotient(product(angular, angular), norm(angular, float3(0.01, 0, 0)));
            weight += (blend.y - blend.x) * smoothPin(
                float3(0.5, 0, 0) + 2.0 * quotient(angular, float3(1, 0, 0) + softAbs));
        }
        mixed += product(circular - smooth, weight);
    }
    float r = 1.5 - 0.5 * max(blend.x, blend.y);
    float3 value = lower(upper(float3(r, 0, 0) - x, float3(r, 0, 0) - y), float3(0))
        + 1.5 * (mixed - float3(1, 0, 0));
    float gradient = length(value.yz);
    return gradient > 0.00000001 ? value.x / gradient : -1.0e20;
}

half4 main(float2 position) {
    float2 point = position - padding;
    float radius = profile.x;
    float2 blend = profile.yz;
    float2 extent = radius * (1.5 - 0.5 * blend);
    if (point.x >= extent.x || point.y >= extent.y) return half4(0);

    // Positive distance lies outside the rounded contour and is erased by DstOut.
    return half4(saturate(0.5 + cornerDistance(point, radius, blend)));
}
"""

