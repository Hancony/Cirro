package com.nevoit.cirro.playback

import android.view.Surface
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private class MvGlowOutput { var surface: Surface? = null }

@Composable
internal fun MvGlowSource(bridge: MvGlowBridge, mediaId: Long) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(bridge, mediaId, lifecycle) {
        val session = MvGlowSession(context, bridge, lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        bridge.session = session
        fun update() {
            session.setEnabled(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        }
        val observer = LifecycleEventObserver { _, _ -> update() }
        lifecycle.addObserver(observer)
        update()
        onDispose {
            lifecycle.removeObserver(observer)
            if (bridge.session === session) bridge.session = null
            session.close()
        }
    }
}

@Composable
internal fun MvVideoGlow(bridge: MvGlowBridge, mediaId: Long, modifier: Modifier = Modifier) {
    val session = bridge.session ?: return
    key(session, mediaId) {
        val output = remember { MvGlowOutput() }
        DisposableEffect(session) {
            onDispose { output.surface?.let(session::detachOutput) }
        }
        AndroidEmbeddedExternalSurface(modifier = modifier, isOpaque = true) {
            onSurface { surface, width, height ->
                output.surface = surface
                session.attachOutput(surface, width, height)
                surface.onChanged { w, h -> session.resize(surface, w, h) }
                surface.onDestroyed {
                    session.detachOutput(surface)
                    if (output.surface === surface) output.surface = null
                }
            }
        }
    }
}
