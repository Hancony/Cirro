// Copyright 2026, kyant0/Shapes contributors
// SPDX-License-Identifier: Apache-2.0

package com.kyant.shapes

// Corresponds to A/B in generic/smooth-corners-module/src/geometry.cpp.
private val Smooth = doubleArrayOf(
    0.0, 0.0, 0.0, 0.07570007, 0.17005241, 0.37458724,
    0.6338182, 0.8429373, 1.0763532, 1.5
)
private val Circular = doubleArrayOf(
    0.0, 0.0, 0.032086037, 0.09369221, 0.19305088, 0.3643064,
    0.57738173, 0.70950264, 0.85374445, 1.0
)
private val EndpointPoints = Array(2) { x ->
    Array(2) { y -> interpolateCornerPoints(x.toDouble(), y.toDouble()) }
}

fun continuousCurvatureSmoothing(edgeLength: Double, radius: Double, adjacentRadius: Double): Double {
    val radiusSum = radius + adjacentRadius
    if (radius <= 0.0) return 0.0
    // Splitting the remaining straight edge in proportion to both radii prevents overlap.
    return ((edgeLength - radiusSum) / (0.5 * radiusSum)).coerceIn(0.0, 1.0)
}

/**
 * 归一化角点，10 个点 (x0,y0)..(x9,y9)，单位为半径。
 * tH/tV 由 [continuousCurvatureSmoothing] 按各边计算，0 为圆角，1 为完全平滑。
 * 返回的数组可能是内部缓存，调用方只读。
 */
fun continuousCurvatureCornerPoints(
    tH: Double = 1.0,
    tV: Double = 1.0
): DoubleArray {
    if ((tH == 0.0 || tH == 1.0) && (tV == 0.0 || tV == 1.0)) {
        return EndpointPoints[tH.toInt()][tV.toInt()]
    }
    return interpolateCornerPoints(tH, tV)
}

private fun interpolateCornerPoints(horizontal: Double, vertical: Double): DoubleArray {
    val points = DoubleArray(20)
    for (index in 0..9) {
        val smoothing = if (index <= 4) horizontal else vertical
        val reverse = 9 - index
        points[2 * index] = 1.0 - (Circular[reverse] + (Smooth[reverse] - Circular[reverse]) * smoothing)
        points[2 * index + 1] = Circular[index] + (Smooth[index] - Circular[index]) * smoothing
    }
    return points
}
