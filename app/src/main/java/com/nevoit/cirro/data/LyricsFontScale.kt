package com.nevoit.cirro.data

import kotlin.math.roundToInt

internal object LyricsFontScale {
    const val Default = 1f
    private const val Units = 20
    private const val MinUnits = 15
    private const val MaxUnits = 25
    const val Min = MinUnits * 1f / Units
    const val Max = MaxUnits * 1f / Units
    const val Step = 1f / Units
    const val Intervals = MaxUnits - MinUnits
    val range = Min..Max

    fun snap(value: Float): Float {
        if (!value.isFinite()) return Default
        val index = ((value.coerceIn(Min, Max) - Min) / Step).roundToInt()
        return (MinUnits + index).toFloat() / Units
    }

    fun label(value: Float): String = "${snap(value).toString().removeSuffix(".0")}x"
}
