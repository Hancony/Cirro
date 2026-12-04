package com.nevoit.cirro.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner

@Composable
internal fun PlayerUnderlay(
    sleeping: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    UnderlayLifecycle(paused = sleeping) {
        // Keep the page tree and its coordinates alive for the closing transition. The fully
        // opaque player covers it, so neither hidden drawing nor STARTED work needs to continue.
        // Gate caller modifiers too, including their background and corner masks.
        Box(
            modifier = Modifier
                .drawWithContent { if (!sleeping) drawContent() }
                .then(modifier),
            content = content,
        )
    }
}

@Composable
internal fun UnderlayLifecycle(paused: Boolean, content: @Composable () -> Unit) {
    val lifecycleOwner = rememberLifecycleOwner(
        maxLifecycle = if (paused) Lifecycle.State.CREATED else Lifecycle.State.RESUMED,
    )
    CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
        content()
    }
}
