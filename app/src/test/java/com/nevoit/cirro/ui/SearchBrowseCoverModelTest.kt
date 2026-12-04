package com.nevoit.cirro.ui

import coil3.size.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchBrowseCoverModelTest {
    @Test
    fun tintStartsOpaqueAndEndsTransparentWithSmoothstepRatherThanALinearFade() {
        assertEquals(255, searchBrowseCoverAlpha(0f))
        assertEquals(215, searchBrowseCoverAlpha(0.25f))
        assertEquals(128, searchBrowseCoverAlpha(0.5f))
        assertEquals(40, searchBrowseCoverAlpha(0.75f))
        assertEquals(0, searchBrowseCoverAlpha(1f))
        val ramp = (0..100).map { searchBrowseCoverAlpha(it / 100f) }
        assertTrue(ramp.zipWithNext().all { (left, right) -> left >= right })
    }

    @Test
    fun outputUsesTheCardHeightInsteadOfAllocatingASquareAtTheFullCardWidth() {
        assertEquals(384, searchBrowseCoverSide(Size(600, 300)))
        assertEquals(256, searchBrowseCoverSide(Size(480, 240)))
        assertEquals(1024, searchBrowseCoverSide(Size.ORIGINAL))
    }
}
