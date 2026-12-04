package com.nevoit.cirro.playback.vinyl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class VinylTintTest {
    private val unchanged = VinylAdjustment(0f, 0f, 0f)

    @Test
    fun defaultStrengthBlendsOneQuarterOfTheFullColorEffect() {
        val original = intArrayOf(0xFF285577.toInt(), 0xFFB9A17F.toInt(), 0xFF808080.toInt())
        val full = original.copyOf()
        val quarter = original.copyOf()
        VinylTint.apply(full, 0xFFB85025.toInt(), unchanged, strength = 1f)
        VinylTint.apply(quarter, 0xFFB85025.toInt(), unchanged)
        for (i in original.indices) for (shift in listOf(0, 8, 16)) {
            val expected = ((original[i] ushr shift) and 255) * 0.75f + ((full[i] ushr shift) and 255) * 0.25f
            assertTrue(abs(((quarter[i] ushr shift) and 255) - expected) <= 1f)
        }
        assertTrue(quarter[2] != original[2])
    }

    @Test
    fun colorBlendPreservesTextureLuminanceAcrossGamutClipping() {
        val random = Random(17)
        val original = IntArray(512) { random.nextInt() or 0xFF000000.toInt() }
        for (tint in listOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFF607C7D.toInt())) {
            val tinted = original.copyOf()
            VinylTint.apply(tinted, tint, unchanged)
            for (i in original.indices) assertEquals(luminance(original[i]), luminance(tinted[i]), 0.6)
        }
    }

    @Test
    fun transparentPixelsAlphaBlackAndWhiteArePreserved() {
        val pixels = intArrayOf(0x00123456, 0x40008080, 0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        VinylTint.apply(pixels, 0xFFFF0000.toInt(), unchanged)
        assertEquals(0x00123456, pixels[0])
        assertEquals(0x40, pixels[1] ushr 24)
        assertEquals(0xFF000000.toInt(), pixels[2])
        assertEquals(0xFFFFFFFF.toInt(), pixels[3])
    }

    @Test
    fun zeroStrengthDoesNotChangeTheTexture() {
        val pixels = intArrayOf(0xFF285577.toInt(), 0xFFB9A17F.toInt())
        val original = pixels.copyOf()
        VinylTint.apply(pixels, 0xFFCC2244.toInt(), unchanged, strength = 0f)
        assertTrue(original.contentEquals(pixels))
    }

    private fun luminance(color: Int): Double =
        0.3 * ((color ushr 16) and 255) + 0.59 * ((color ushr 8) and 255) + 0.11 * (color and 255)
}
