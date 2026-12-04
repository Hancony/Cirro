package com.nevoit.cirro.ui

import android.graphics.BlendMode
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import kotlin.math.ceil
import kotlin.math.log2

@RequiresApi(33)
internal class ListGradientBlur(
    width: Int,
    height: Int,
    private val algorithm: ListBlurAlgorithm,
    gradientHeight: Float,
    private val minRadius: Float,
    fadeHeight: Float,
) {
    private data class Level(val left: Int, val top: Int, val width: Int, val height: Int) {
        fun toUniform() = floatArrayOf(left.toFloat(), top.toFloat(), width.toFloat(), height.toFloat())
    }

    private val source = Level(0, 0, width, height)
    private val isQuartzCore = algorithm == ListBlurAlgorithm.QuartzCore
    private val blendWithFullResolution = algorithm == ListBlurAlgorithm.HyperOSPrefiltered
    private val isLowResolution = blendWithFullResolution || algorithm == ListBlurAlgorithm.HyperOSLowRes
    // HWUI centers the image in an aligned, mirrored border before creating the mip chain.
    // The backdrop filter output bounds limit how much of that border fits in the atlas.
    private val pyramidWidth = if (!isQuartzCore) {
        paddedSize(width).takeIf { it / 2 + it / 4 <= width } ?: width
    } else width
    private val pyramidHeight = if (!isQuartzCore) {
        paddedSize(height).takeIf { it / 2 <= height } ?: height
    } else height
    private val paddingX = ((pyramidWidth - width) / 2).toFloat()
    private val paddingY = ((pyramidHeight - height) / 2).toFloat()
    private val levels = buildList {
        var left = 0
        var top = 0
        for (index in 1..MaxLevel) {
            val levelWidth = pyramidWidth shr index
            val levelHeight = pyramidHeight shr index
            if (levelWidth == 0 || levelHeight == 0) break
            add(Level(left, top, levelWidth, levelHeight))
            // Stack the smaller mips beside the first so the aligned pyramid fits in the strip.
            if (index == 1) left = levelWidth else top += levelHeight
        }
    }
    private val pyramid = mutableListOf<RenderEffect>()
    private val lodShader = if (isLowResolution) LowResolutionLodShader else LodShader
    private val original by lazy {
        RuntimeShader(if (isQuartzCore) AppleOriginalShader else lodShader + OriginalShader).apply {
            setFloatUniform("height", gradientHeight)
            if (isQuartzCore) setFloatUniform("sourceSize", width.toFloat(), height.toFloat())
            if (isLowResolution) setFloatUniform("fadeStart", (gradientHeight - fadeHeight).coerceAtLeast(0f))
        }
    }
    private val reconstruct by lazy {
        RuntimeShader(if (isQuartzCore) AppleReconstructShader else lodShader + ReconstructShader).apply {
            setFloatUniform("height", gradientHeight)
            if (isQuartzCore) {
                setFloatUniform("sourceSize", width.toFloat(), height.toFloat())
            } else {
                setFloatUniform("padding", paddingX, paddingY)
            }
            if (isLowResolution) setFloatUniform("fadeStart", (gradientHeight - fadeHeight).coerceAtLeast(0f))
            setFloatUniform("levels", FloatArray(MaxLevel * 4).also { values ->
                levels.forEachIndexed { i, level -> level.toUniform().copyInto(values, i * 4) }
            })
        }
    }

    fun create(radius: Float): RenderEffect? {
        val lodInput = if (isQuartzCore) {
            if (radius < 2f) 1f + radius * .5f else radius
        } else radius * RadiusToLod
        val levelCount = ceil(log2(lodInput)).toInt().coerceIn(0, levels.size)
        if (levelCount == 0) return null

        while (pyramid.size < levelCount) {
            val index = pyramid.size
            val input = if (index == 0) source else levels[index - 1]
            val output = levels[index]
            val shader = RuntimeShader(
                if (isQuartzCore) AppleDownsampleShader else DownsampleShader
            ).apply {
                setIntUniform("firstLevel", if (index == 0) 1 else 0)
                if (!isQuartzCore) setFloatUniform("padding", paddingX, paddingY)
                setFloatUniform("previous", input.toUniform())
                setFloatUniform("next", output.toUniform())
                setFloatUniform(
                    "atlasSize",
                    (levels[0].width + (levels.getOrNull(1)?.width ?: 0)).toFloat(),
                    levels[0].height.toFloat(),
                )
            }
            val pass = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val previous = pyramid.lastOrNull()
            pyramid += if (previous == null) pass else RenderEffect.createChainEffect(pass, previous)
        }

        reconstruct.setFloatUniform("radius", radius)
        if (isLowResolution) {
            val floor = minRadius.coerceAtMost(radius)
            reconstruct.setFloatUniform("minRadius", floor)
        }
        reconstruct.setFloatUniform("maxLevel", levelCount.toFloat())
        val blurredPart = RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(reconstruct, "content"),
            pyramid[levelCount - 1],
        )
        // The full-resolution list already supplies the sharp contribution under the overlay.
        if (blendWithFullResolution) return blurredPart

        original.setFloatUniform("radius", radius)
        if (isLowResolution) original.setFloatUniform("minRadius", minRadius.coerceAtMost(radius))
        val sharpPart = RenderEffect.createRuntimeShaderEffect(original, "content")
        return RenderEffect.createBlendModeEffect(sharpPart, blurredPart, BlendMode.PLUS)
    }
}

@RequiresApi(33)
internal fun listBlurBoxPrefilter(width: Int, height: Int, halfResolution: Boolean): RenderEffect {
    val boxShader = if (halfResolution) HalfResolutionBoxShader else ThirdResolutionBoxShader
    val shader = RuntimeShader(BoxPrefilterSampling + boxShader).apply {
        setFloatUniform("lastTexel", width - 0.5f, height - 0.5f)
    }
    return RenderEffect.createRuntimeShaderEffect(shader, "content")
}

private const val BoxPrefilterSampling = """
    uniform shader content;
    uniform float2 lastTexel;

    half4 texel(float2 p) {
        return content.eval(clamp(p, float2(0.5), lastTexel));
    }
"""

private const val HalfResolutionBoxShader = """
    half4 main(float2 p) {
        // Both source texels around each half-resolution sample share the same 2x2 average.
        float2 c = floor(p * 0.5) * 2.0 + 0.5;
        return (texel(c) + texel(c + float2(1.0, 0.0)) +
                texel(c + float2(0.0, 1.0)) + texel(c + float2(1.0, 1.0))) * 0.25;
    }
"""

private const val ThirdResolutionBoxShader = """
    half4 main(float2 p) {
        float2 c = floor(p) + 0.5;
        return (texel(c + float2(-1.0, -1.0)) + texel(c + float2(0.0, -1.0)) +
                texel(c + float2(1.0, -1.0)) + texel(c + float2(-1.0, 0.0)) +
                texel(c) + texel(c + float2(1.0, 0.0)) +
                texel(c + float2(-1.0, 1.0)) + texel(c + float2(0.0, 1.0)) +
                texel(c + float2(1.0, 1.0))) * (1.0 / 9.0);
    }
"""

private const val MaxLevel = 6
private const val RadiusToLod = 4f / 3f
private const val MipAlignment = 1 shl MaxLevel

private fun paddedSize(size: Int) = ((size + 2 * MipAlignment - 1) / MipAlignment) * MipAlignment

// HyperOS libhwui Build ID 3e205ada757ca16805f9c0d3462c2cf5.
// Gradient sampling at 0x52c5c, BetterDown at 0xa3d61, and mip padding at 0xa3e07c.
// RenderEffect supplies one input per shader, so combine the mip atlas and original as two branches.
private const val LodShader = """
    uniform shader content;
    uniform float height;
    uniform float radius;

    float blurLod(float y) {
        float r = radius * (1.0 - smoothstep(0.0, height, y));
        return clamp(log2(max(r * 1.333333, 1.0)), 0.0, 6.0);
    }

    float edgeOpacity(float y) { return 1.0; }
"""

private const val LowResolutionLodShader = """
    uniform shader content;
    uniform float height;
    uniform float radius;
    uniform float minRadius;
    uniform float fadeStart;

    float blurLod(float y) {
        float r = mix(radius, minRadius, smoothstep(0.0, height, y));
        return clamp(log2(max(r * 1.333333, 1.0)), 0.0, 6.0);
    }

    float edgeOpacity(float y) { return 1.0 - smoothstep(fadeStart, height, y); }
"""

private const val OriginalShader = """
    half4 main(float2 p) {
        float weight = edgeOpacity(p.y) * (1.0 - min(blurLod(p.y), 1.0));
        if (weight <= 0.0) return half4(0.0);
        return content.eval(p) * half(weight);
    }
"""

// Sample centers explicitly because a runtime image filter's child may use nearest interpolation.
private const val TileSampling = """
    half4 texel(float2 p, float4 tile) {
        return content.eval(tile.xy + clamp(p, float2(0.5), tile.zw - 0.5));
    }

    half4 bilinear(float2 p, float4 tile) {
        float2 q = floor(p - 0.5) + 0.5;
        half2 t = half2(p - q);
        half4 a = mix(texel(q, tile), texel(q + float2(1.0, 0.0), tile), t.x);
        half4 b = mix(texel(q + float2(0.0, 1.0), tile),
                      texel(q + float2(1.0, 1.0), tile), t.x);
        return mix(a, b, t.y);
    }
"""

private const val DownsampleShader = """
    uniform shader content;
    uniform int firstLevel;
    uniform float2 padding;
    uniform float4 previous;
    uniform float4 next;
    uniform float2 atlasSize;

    float4 samplePositions(float center, float extent) {
        float4 coordinates = center + float4(-1.5, -0.5, 0.5, 1.5);
        if (firstLevel == 0) return clamp(coordinates, 0.5, extent - 0.5);
        float period = 2.0 * extent;
        float4 folded = mod(coordinates, period);
        return min(folded, period - folded);
    }

    half4 main(float2 p) {
        float2 local = p - next.xy;
        if (all(greaterThanEqual(local, float2(0.0))) && all(lessThan(local, next.zw))) {
            float2 center = (floor(local) + 0.5) * 2.0;
            if (firstLevel != 0) center -= padding;
            float4 x = samplePositions(center.x, previous.z) + previous.x;
            float4 y = samplePositions(center.y, previous.w) + previous.y;
            // BetterDown averages four bilinear samples whose pixel footprints overlap.
            half4 middle = content.eval(float2(x.y, y.y)) + content.eval(float2(x.z, y.y)) +
                           content.eval(float2(x.y, y.z)) + content.eval(float2(x.z, y.z));
            half4 outer = content.eval(float2(x.y, y.x)) + content.eval(float2(x.z, y.x)) +
                          content.eval(float2(x.x, y.y)) + content.eval(float2(x.w, y.y)) +
                          content.eval(float2(x.x, y.z)) + content.eval(float2(x.w, y.z)) +
                          content.eval(float2(x.y, y.w)) + content.eval(float2(x.z, y.w));
            return middle * 0.125 + outer * 0.0625;
        }
        if (firstLevel == 0 && all(lessThan(p, atlasSize))) return content.eval(p);
        return half4(0.0);
    }
"""

private const val MipTiles = """
    uniform float4 levels[6];

    // Android's runtime shader compiler requires constant uniform array indices.
    float4 tileForLevel(float level) {
        if (level < 2.0) return levels[0];
        if (level < 3.0) return levels[1];
        if (level < 4.0) return levels[2];
        if (level < 5.0) return levels[3];
        if (level < 6.0) return levels[4];
        return levels[5];
    }
"""

private const val ReconstructShader = MipTiles + TileSampling + """
    uniform float maxLevel;
    uniform float2 padding;

    half4 reconstruct(float2 p, float level) {
        float4 tile = tileForLevel(level);
        float2 d = (p + padding) * exp2(-level) - 0.5;
        float2 c = floor(d);
        float2 f = d - c;
        float2 x = 1.0 - f;
        float2 x3 = x * x * x;
        float2 coeff = 0.5 * x * x + 0.5 * x + 1.0 / 6.0;
        float2 w1 = coeff - x3 / 3.0;
        float2 w2 = 1.0 - w1;
        float2 a = (coeff - 0.5 * x3) / w1 + c - 0.5;
        float2 b = (f * f * f / 6.0) / w2 + c + 1.5;
        return bilinear(a, tile) * half(w1.x * w1.y) +
               bilinear(float2(b.x, a.y), tile) * half(w2.x * w1.y) +
               bilinear(float2(a.x, b.y), tile) * half(w1.x * w2.y) +
               bilinear(b, tile) * half(w2.x * w2.y);
    }

    half4 main(float2 p) {
        float lod = min(blurLod(p.y), maxLevel);
        float opacity = edgeOpacity(p.y);
        if (lod <= 0.0 || opacity <= 0.0) return half4(0.0);
        if (lod < 1.0) return reconstruct(p, 1.0) * half(lod * opacity);
        float lower = floor(lod);
        half4 low = reconstruct(p, lower);
        float t = lod - lower;
        if (t <= 0.0) return low * half(opacity);
        return mix(low, reconstruct(p, lower + 1.0), half(t)) * half(opacity);
    }
"""

// QuartzCore 26B131, variable_blur_downsample_frag and the default quality-2 resolve.
private const val AppleDownsampleShader = """
    uniform shader content;
    uniform int firstLevel;
    uniform float4 previous;
    uniform float4 next;
    uniform float2 atlasSize;
""" + TileSampling + """
    half4 main(float2 p) {
        float2 local = p - next.xy;
        if (all(greaterThanEqual(local, float2(0.0))) && all(lessThan(local, next.zw))) {
            float2 c = local * previous.zw / next.zw;
            const float d = 1.960085034;
            const float e = 3.920675993;
            half4 axial = bilinear(c + float2(d, 0), previous) + bilinear(c - float2(d, 0), previous) +
                          bilinear(c + float2(0, d), previous) + bilinear(c - float2(0, d), previous);
            half4 diagonal = bilinear(c + float2(d, d), previous) + bilinear(c - float2(d, d), previous) +
                             bilinear(c + float2(d, -d), previous) + bilinear(c + float2(-d, d), previous);
            half4 outer = bilinear(c + float2(e, 0), previous) + bilinear(c - float2(e, 0), previous) +
                          bilinear(c + float2(0, e), previous) + bilinear(c - float2(0, e), previous);
            return bilinear(c, previous) * 0.105497 + axial * 0.090186 +
                   diagonal * 0.077098 + outer * 0.056341;
        }
        if (firstLevel == 0 && all(lessThan(p, atlasSize))) return content.eval(p);
        return half4(0.0);
    }
"""

private const val AppleResolve = """
    uniform shader content;
    uniform float height;
    uniform float radius;
    uniform float2 sourceSize;

    float appleLod(float y) {
        float r = radius * (1.0 - smoothstep(0.0, height, y));
        return max(0.0, log2(r < 2.0 ? 1.0 + 0.5 * r : r));
    }
""" + TileSampling + """
    half4 resolveLevel(float2 p, float lod, float4 tile) {
        float2 scale = tile.zw / sourceSize;
        float2 c = p * scale;
        float2 delta = scale * (0.25 * lod);
        return (bilinear(c + delta, tile) + bilinear(c - delta, tile) +
                bilinear(c + float2(delta.x, -delta.y), tile) +
                bilinear(c + float2(-delta.x, delta.y), tile)) * 0.25;
    }
"""

private const val AppleOriginalShader = AppleResolve + """
    half4 main(float2 p) {
        float lod = appleLod(p.y);
        if (lod <= 0.0) return content.eval(p);
        if (lod >= 1.0) return half4(0.0);
        return resolveLevel(p, lod, float4(0.0, 0.0, sourceSize)) * half(1.0 - lod);
    }
"""

private const val AppleReconstructShader = AppleResolve + MipTiles + """
    uniform float maxLevel;

    half4 main(float2 p) {
        float lod = appleLod(p.y);
        if (lod <= 0.0) return half4(0.0);
        float level = min(lod, maxLevel);
        if (level < 1.0) return resolveLevel(p, lod, levels[0]) * half(level);
        float lower = floor(level);
        float t = level - lower;
        half4 low = resolveLevel(p, lod, tileForLevel(lower));
        if (t <= 0.0) return low;
        return mix(low, resolveLevel(p, lod, tileForLevel(lower + 1.0)), half(t));
    }
"""
