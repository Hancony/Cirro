package com.nevoit.material.core.component

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class ModalBottomDialogState internal constructor(initiallyOpen: Boolean, initialGeneration: Long = 0) {
    var isOpen by mutableStateOf(initiallyOpen)
        private set
    internal var isPresented by mutableStateOf(initiallyOpen)
        private set
    internal var generation by mutableLongStateOf(initialGeneration)
        private set

    fun show() {
        generation++
        isPresented = true
        isOpen = true
    }

    fun dismiss() { isOpen = false }

    internal fun finish(generation: Long): Boolean {
        if (this.generation != generation || isOpen) return false
        isPresented = false
        return true
    }

    internal fun cancel(generation: Long) {
        if (this.generation != generation) return
        dismiss()
        finish(generation)
    }

    internal companion object {
        val Saver = listSaver<ModalBottomDialogState, Any>(
            save = { listOf(it.isOpen, it.generation) },
            restore = { ModalBottomDialogState(it[0] as Boolean, it[1] as Long) },
        )
    }
}

@Composable
fun rememberModalBottomDialogState(initiallyOpen: Boolean = false): ModalBottomDialogState =
    rememberSaveable(saver = ModalBottomDialogState.Saver) { ModalBottomDialogState(initiallyOpen) }

private class ModalBottomDialogRequest(
    val state: ModalBottomDialogState,
    val generation: Long,
    val locals: State<CompositionLocalContext>,
    val modifier: State<Modifier>,
    val onDismissed: State<() -> Unit>,
    val overlay: State<@Composable BoxScope.(dismiss: () -> Unit) -> Unit>,
    val content: State<@Composable ColumnScope.(dismiss: () -> Unit) -> Unit>,
)

private class ModalBottomDialogHostState {
    var request by mutableStateOf<ModalBottomDialogRequest?>(null)
        private set

    fun present(next: ModalBottomDialogRequest) {
        val previous = request
        request = next
        if (previous !== next) previous?.state?.cancel(previous.generation)
    }

    fun withdraw(previous: ModalBottomDialogRequest) {
        if (request === previous && previous.state.generation == previous.generation) previous.state.dismiss()
    }

    fun finish(previous: ModalBottomDialogRequest) {
        if (request !== previous || previous.state.isOpen || previous.state.generation != previous.generation) return
        request = null
        if (previous.state.finish(previous.generation)) previous.onDismissed.value()
    }
}

private val LocalModalBottomDialogHost = staticCompositionLocalOf<ModalBottomDialogHostState> {
    error("ModalBottomDialog must be inside ModalBottomDialogHost")
}

@Composable
fun ModalBottomDialogHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val host = remember { ModalBottomDialogHostState() }
    val window = LocalActivity.current?.window
    val view = LocalView.current
    val presented = host.request != null
    DisposableEffect(window, view, presented) {
        if (window == null || !presented) return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        val navigationBars = WindowInsetsCompat.Type.navigationBars()
        val previousBehavior = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(navigationBars)
        onDispose {
            controller.systemBarsBehavior = previousBehavior
            controller.show(navigationBars)
        }
    }
    CompositionLocalProvider(LocalModalBottomDialogHost provides host) {
        Box(modifier.fillMaxSize()) {
            content()
            host.request?.let { request ->
                key(request) {
                    CompositionLocalProvider(request.locals.value) {
                        ModalBottomDialogLayer(
                            expanded = request.state.isOpen,
                            onDismiss = request.state::dismiss,
                            onClosed = { host.finish(request) },
                            modifier = request.modifier.value,
                            overlay = request.overlay.value,
                            content = request.content.value,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ModalBottomDialog(
    onDismissed: () -> Unit = {},
    modifier: Modifier = Modifier,
    state: ModalBottomDialogState = rememberModalBottomDialogState(initiallyOpen = true),
    overlay: @Composable BoxScope.(dismiss: () -> Unit) -> Unit = {},
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    if (!state.isPresented) return
    val host = LocalModalBottomDialogHost.current
    val locals = rememberUpdatedState(currentCompositionLocalContext)
    val currentModifier = rememberUpdatedState(modifier)
    val currentOnDismissed = rememberUpdatedState(onDismissed)
    val currentOverlay = rememberUpdatedState(overlay)
    val currentContent = rememberUpdatedState(content)
    val request = remember(host, state, state.generation) {
        ModalBottomDialogRequest(state, state.generation, locals, currentModifier, currentOnDismissed, currentOverlay, currentContent)
    }
    DisposableEffect(host, request) {
        host.present(request)
        onDispose { host.withdraw(request) }
    }
}
