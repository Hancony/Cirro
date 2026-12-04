package com.nevoit.cirro.playback

import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import java.util.concurrent.atomic.AtomicLong

internal class MvInsetsTrace {
    private val last = mutableMapOf<String, String>()

    fun event(message: String) {
        Log.i("CirroMvInsets", "#${sequence.incrementAndGet()} $message")
    }

    fun changed(name: String, value: String) {
        if (last.put(name, value) != value) event("$name $value")
    }

    private companion object {
        val sequence = AtomicLong()
    }
}

@Composable
internal fun Modifier.tracedMvNavigationPadding(
    name: String,
    fullscreen: MvFullscreenState,
    insets: WindowInsets,
): Modifier {
    val context = LocalContext.current
    if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) {
        return windowInsetsPadding(insets)
    }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val trace = remember(name) { MvInsetsTrace() }
    val consumed = remember(name) { IntArray(4) }
    fun values(value: WindowInsets) = intArrayOf(value.getLeft(density, direction), value.getTop(density),
        value.getRight(density, direction), value.getBottom(density))
    return onConsumedWindowInsetsChanged { before ->
        values(before).copyInto(consumed)
        trace.changed("$name.consumedBefore", consumed.contentToString())
    }.windowInsetsPadding(insets).onConsumedWindowInsetsChanged { after ->
        val total = values(after)
        val applied = IntArray(4) { total[it] - consumed[it] }
        trace.changed("$name.padding", "input=${values(insets).contentToString()} " +
            "before=${consumed.contentToString()} after=${total.contentToString()} applied=${applied.contentToString()} " +
            "active=${fullscreen.mediaId != null} saved=${fullscreen.navigationRestore}")
    }.onGloballyPositioned { coordinates ->
        val input = values(insets)
        val applied = IntArray(4) { (input[it] - consumed[it]).coerceAtLeast(0) }
        trace.changed("$name.placed", "size=${coordinates.size} position=${coordinates.positionInWindow()} " +
            "input=${input.contentToString()} consumed=${consumed.contentToString()} applied=${applied.contentToString()} " +
            "active=${fullscreen.mediaId != null} saved=${fullscreen.navigationRestore}")
    }
}
