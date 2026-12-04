package com.nevoit.cirro.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
internal fun rememberFastForwardPress(connection: PlaybackConnection): (Boolean) -> Unit {
    val owner = remember(connection) { Any() }
    val resumed = remember(connection) { mutableStateOf(false) }
    LifecycleResumeEffect(connection, owner) {
        resumed.value = true
        onPauseOrDispose {
            resumed.value = false
            connection.setFastForward(owner, false)
        }
    }
    return remember(connection, owner, resumed) {
        { pressed -> connection.setFastForward(owner, pressed && resumed.value) }
    }
}
