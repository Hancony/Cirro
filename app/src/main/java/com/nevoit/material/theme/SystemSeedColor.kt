package com.nevoit.material.theme

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

@Composable
fun rememberSystemSeedColor(): Color {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var color by remember(context, configuration) { mutableStateOf(systemSeedColor(context)) }
    // Wallpaper/theme changes can happen while this activity is in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { color = systemSeedColor(context) }
    return color
}

fun systemSeedColor(context: Context): Color =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Color(context.getColor(android.R.color.system_accent1_600))
    } else {
        FallbackSeedColor
    }

internal val FallbackSeedColor = Color(0xFF6750A4)
