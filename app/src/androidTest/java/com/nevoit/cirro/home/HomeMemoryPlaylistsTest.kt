package com.nevoit.cirro.home

import com.nevoit.cirro.data.model.MemoryPeriod
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeMemoryPlaylistsTest {
    @Test
    fun annualAndMonthlyPeriodsHaveDistinctDisplayLabels() {
        assertEquals("'24", MemoryPeriod(2024).number)
        assertEquals("9", MemoryPeriod(2026, 9).number)
    }
}
