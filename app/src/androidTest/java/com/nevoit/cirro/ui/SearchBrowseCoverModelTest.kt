package com.nevoit.cirro.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.core.graphics.ColorUtils
import com.materialkolor.hct.Hct
import com.nevoit.cirro.palette.coverSeedFromBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class SearchBrowseCoverModelTest {
    @Test
    fun quarterWidthIsSolidAndTheEnlargedCoverHasASmoothTintOverlay() {
        val source = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            setPixels(IntArray(16 * 16) { if (it % 16 < 4) Color.BLUE else Color.WHITE }, 0, 16, 0, 0, 16, 16)
        }
        val seed = Hct.fromInt(checkNotNull(coverSeedFromBitmap(source)).seed)
        val tint = Hct.from(seed.hue, seed.chroma, 50.0).toInt()
        val output = renderSearchBrowseCover(source, 16)
        try {
            assertEquals(32, output.width)
            assertEquals(16, output.height)
            for (x in 0..8) assertEquals(tint, output.getPixel(x, 8))
            assertEquals(50.0, Hct.fromInt(output.getPixel(0, 8)).tone, 0.3)
            assertEquals(Color.WHITE, output.getPixel(31, 8))
            val alpha = searchBrowseCoverAlpha(12f / 23f) / 255f
            val middle = output.getPixel(20, 8)
            for (channel in listOf(Color::red, Color::green, Color::blue)) {
                val expected = (channel(tint) * alpha + 255 * (1f - alpha)).roundToInt()
                assertTrue(abs(channel(middle) - expected) <= 1)
            }
        } finally {
            output.recycle()
            source.recycle()
        }
    }

    @Test
    fun enlargedCoverCropsVerticallyInsteadOfStretchingTheSquare() {
        val source = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            setPixels(IntArray(16 * 16) {
                when (it / 16) {
                    0, 1 -> Color.RED
                    14, 15 -> Color.GREEN
                    else -> Color.WHITE
                }
            }, 0, 16, 0, 0, 16, 16)
        }
        val output = renderSearchBrowseCover(source, 16)
        try {
            for (y in 0 until 16) assertEquals(Color.WHITE, output.getPixel(31, y))
        } finally {
            output.recycle()
            source.recycle()
        }
    }

    @Test
    fun coverHueAndSaturationMatchTheTintWhileKeepingLightness() {
        val originalColor = Color.rgb(176, 96, 96)
        val source = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            setPixels(IntArray(16 * 16) { if (it % 16 < 12) Color.BLUE else originalColor }, 0, 16, 0, 0, 16, 16)
        }
        val output = renderSearchBrowseCover(source, 16)
        try {
            val tint = FloatArray(3).also { ColorUtils.colorToHSL(output.getPixel(0, 8), it) }
            val actual = FloatArray(3).also { ColorUtils.colorToHSL(output.getPixel(31, 8), it) }
            val original = FloatArray(3).also { ColorUtils.colorToHSL(originalColor, it) }
            assertTrue(abs(tint[1] - original[1]) > 0.1f)
            assertEquals(tint[0], actual[0], 1f)
            assertEquals(tint[1], actual[1], 0.01f)
            assertEquals(original[2], actual[2], 0.01f)
            assertEquals(originalColor, source.getPixel(15, 8))
        } finally {
            output.recycle()
            source.recycle()
        }
    }
}
