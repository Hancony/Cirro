// Copyright 2024, Christopher Banes and the Haze project contributors
// SPDX-License-Identifier: Apache-2.0

package com.nevoit.material.core.modifier

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

sealed interface BlurInputScale {
    data object None : BlurInputScale
    data object Auto : BlurInputScale

    data class Fixed(val scale: Float) : BlurInputScale {
        init {
            require(scale.isFinite() && scale > 0f && scale <= 1f) {
                "scale must be finite and in 0 < scale <= 1"
            }
        }
    }

    companion object {
        val Default: BlurInputScale = None
    }
}

internal fun BlurInputScale.resolve(blurRadius: Dp): Float = when (this) {
    BlurInputScale.None -> 1f
    BlurInputScale.Auto -> if (blurRadius < 7.dp) 1f else 0.5f
    is BlurInputScale.Fixed -> scale
}
