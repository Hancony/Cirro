package com.nevoit.material.core.modifier

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

@SdkSuppress(minSdkVersion = 33)
class ProgressiveBlurTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun progressiveBlurFiltersTheTopPreservesTheBottomAndRefreshesItsSource() {
        val enabled = mutableStateOf(false)
        val inputScale = mutableStateOf<BlurInputScale>(BlurInputScale.None)
        val inverted = mutableStateOf(false)
        compose.setContent {
            Canvas(
                Modifier.size(200.dp)
                    .testTag("blur-pattern")
                    .progressiveTopBlur(100.dp, 24.dp, inputScale.value, enabled = enabled.value),
            ) {
                val stripe = 2.dp.toPx()
                val count = (size.width / stripe).toInt() + 1
                for (index in 0..count) {
                    val white = (index % 2 == 0) != inverted.value
                    drawRect(
                        if (white) Color.White else Color.Black,
                        topLeft = Offset(index * stripe, 0f),
                        size = Size(stripe, size.height),
                    )
                }
            }
        }
        val pattern = compose.onNodeWithTag("blur-pattern")
        val original = pattern.captureToImage().toPixelMap()
        fun contrast(pixels: PixelMap, y: Int): Float {
            val row = (pixels.width / 4 until pixels.width * 3 / 4).map { pixels[it, y].red }
            return row.max() - row.min()
        }
        for (scale in listOf(BlurInputScale.None, BlurInputScale.Auto, BlurInputScale.Fixed(0.25f))) {
            compose.runOnIdle {
                inputScale.value = scale
                enabled.value = true
            }
            val filtered = pattern.captureToImage().toPixelMap()
            val top = filtered.height / 10
            val bottom = filtered.height * 4 / 5
            assertTrue("No progressive blur for $scale", contrast(filtered, top) < contrast(original, top) * 0.5f)
            for (x in filtered.width / 4 until filtered.width * 3 / 4) {
                assertEquals("Bottom changed for $scale at $x", original[x, bottom].red, filtered[x, bottom].red, 0.01f)
            }
        }
        compose.runOnIdle { inverted.value = true }
        val updated = pattern.captureToImage().toPixelMap()
        val bottom = updated.height * 4 / 5
        assertTrue(abs(updated[updated.width / 2, bottom].red - original[updated.width / 2, bottom].red) > 0.9f)
        val top = updated.height / 10
        assertTrue(contrast(updated, top) < contrast(original, top) * 0.5f)
    }
}
