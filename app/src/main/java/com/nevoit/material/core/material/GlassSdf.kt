package com.nevoit.material.core.material

import org.intellij.lang.annotations.Language

// The smooth-corner fit and bevel profile come from the HyperOS normal-map shader
// (generic/hyperos-study/embedded-7d08b.sksl). All distances use local pixels.
@Language("AGSL")
internal const val GLASS_SDF_AGSL = """
// offset is measured from the outer corner, with both axes positive outward.
// Distance is negative inside. Smooth-corner axisMix ranges from 0 (smooth) to 1 (circular).
float glassCornerDistance(float2 offset, float radius, float2 axisMix, bool circular) {
    if (circular || radius <= 0.0) {
        float r = max(radius, 0.0);
        float2 q = offset + r;
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    const float extentScale = 1.5286649465560913;
    float extent = extentScale * radius;
    float2 q = max(float2(0.0), (offset + extent) / extent);
    float largest = max(q.x, q.y);
    float ratio = largest > 0.0 ? min(q.x, q.y) / largest : 0.0;
    float fit = (((-0.7391197269 * ratio + 2.4034927648) * ratio - 2.4907319173)
        * ratio + 0.4768708960) * ratio + 0.4747847594;
    float radial = length(q);
    float correction = ratio * ratio * min(radial, 1.0) * fit;
    float smoothDistance = radial - correction / (1.0 - correction);
    float circularDistance = 0.6541655659675598
        * length(max(float2(0.0), extentScale * q - 0.5286650061607361))
        + 0.3458344340324402;
    float yWeight = q.y > q.x ? ratio - 0.5 : 1.5 - ratio;
    float blend = mix(axisMix.x, axisMix.y, clamp(yWeight, 0.0, 1.0));
    float blendedExtent = mix(extent, radius, max(axisMix.x, axisMix.y));
    return min(max(offset.x, offset.y) + blendedExtent, 0.0)
        + extent * (mix(smoothDistance, circularDistance, blend) - 1.0);
}

float glassBevelHeight(float distance, float edgeWidth, float edgePower) {
    if (distance >= 0.0) return distance;

    float depth = -distance / edgeWidth;
    if (depth >= 0.85) return -edgeWidth;

    float t = 0.5 + 0.5 * sqrt(depth);
    float smootherStep = t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    float profile = 1.0 - pow(clamp(2.0 - 2.0 * smootherStep, 0.0, 1.0), edgePower);
    return -edgeWidth * profile;
}

// Use the raw distance for coverage. The bevel remaps distance only for the surface normal.
float3 glassCornerNormal(
    float2 offset, float radius, float2 axisMix, bool circular,
    float distance, float edgeWidth, float edgePower
) {
    // A subpixel step avoids cancellation with large pixel coordinates and samples across the bevel.
    const float step = 0.125;
    if (edgeWidth <= 0.0 || distance <= -edgeWidth - step) {
        return float3(0.0, 0.0, 1.0);
    }

    float2 dx = float2(step, 0.0);
    float2 dy = float2(0.0, step);
    float right = glassBevelHeight(glassCornerDistance(offset + dx, radius, axisMix, circular), edgeWidth, edgePower);
    float left = glassBevelHeight(glassCornerDistance(offset - dx, radius, axisMix, circular), edgeWidth, edgePower);
    float bottom = glassBevelHeight(glassCornerDistance(offset + dy, radius, axisMix, circular), edgeWidth, edgePower);
    float top = glassBevelHeight(glassCornerDistance(offset - dy, radius, axisMix, circular), edgeWidth, edgePower);
    return normalize(float3(right - left, bottom - top, step * 2.0));
}
"""
