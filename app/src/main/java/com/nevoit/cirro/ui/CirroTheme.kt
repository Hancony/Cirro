package com.nevoit.cirro.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevoit.cirro.data.UiSettingsStore
import com.nevoit.material.theme.LocalDynamicPalette
import com.nevoit.material.theme.LocalPaletteAccent
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.rememberSystemSeedColor
import org.koin.compose.koinInject

@Composable
internal fun CirroTheme(content: @Composable () -> Unit) {
    val settings = koinInject<UiSettingsStore>()
    val accent by settings.accentColor.collectAsStateWithLifecycle()
    val dynamicAccentEnabled by settings.dynamicAccentEnabled.collectAsStateWithLifecycle()
    val dynamic = dynamicAccentEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val color = if (dynamic) {
        rememberSystemSeedColor()
    } else {
        accent.color
    }
    CompositionLocalProvider(
        LocalPaletteAccent provides color,
        LocalDynamicPalette provides dynamic,
    ) {
        MaterialTheme(content = content)
    }
}
