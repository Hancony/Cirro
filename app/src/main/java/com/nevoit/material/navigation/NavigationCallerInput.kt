package com.nevoit.material.navigation

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize

internal fun Modifier.navigationCallerReturnInput(
    onGestureActiveChanged: (Boolean) -> Unit,
    onReopen: () -> Unit,
): Modifier = then(NavigationCallerReturnInputElement(onGestureActiveChanged, onReopen))

private data class NavigationCallerReturnInputElement(
    val onGestureActiveChanged: (Boolean) -> Unit,
    val onReopen: () -> Unit,
) : ModifierNodeElement<NavigationCallerReturnInputNode>() {
    override fun create() = NavigationCallerReturnInputNode(onGestureActiveChanged, onReopen)

    override fun update(node: NavigationCallerReturnInputNode) {
        node.onGestureActiveChanged = onGestureActiveChanged
        node.onReopen = onReopen
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "navigationCallerReturnInput"
    }
}

private class NavigationCallerReturnInputNode(
    var onGestureActiveChanged: (Boolean) -> Unit,
    var onReopen: () -> Unit,
) : Modifier.Node(), PointerInputModifierNode, CompositionLocalConsumerModifierNode {
    private var pointerId: PointerId? = null
    private var downPosition = Offset.Zero
    private var isTap = false

    // Sharing must be on the page itself, which is the sibling of the underlay.
    override fun sharePointerInputWithSiblings(): Boolean = true

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        val coordinates = requireLayoutCoordinates()
        if (pointerId == null) {
            val down = pointerEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                ?: return
            pointerId = down.id
            // The animated page's local coordinates move even when the finger stays still.
            downPosition = coordinates.localToRoot(down.position)
            isTap = !down.isConsumed && pointerEvent.changes.size == 1
            onGestureActiveChanged(true)
        }

        val change = pointerEvent.changes.firstOrNull { it.id == pointerId }
        if (change == null) {
            isTap = false
            if (pointerEvent.changes.none { it.pressed }) onCancelPointerInput()
            return
        }
        val distance = (coordinates.localToRoot(change.position) - downPosition).getDistance()
        if (
            isTap && (
                change.isConsumed || pointerEvent.changes.size != 1 ||
                    distance > currentValueOf(LocalViewConfiguration).touchSlop
                )
        ) {
            isTap = false
        }

        if (!change.pressed) {
            if (isTap && pointerEvent.changes.none { it.pressed }) {
                // Leave down and movement available to scrolling; reserve only a confirmed tap's up.
                change.consume()
                // Reopen before ending the gesture, so exit cleanup cannot dispose this entry first.
                onReopen()
            }
            isTap = false
            if (pointerEvent.changes.none { it.pressed }) onCancelPointerInput()
        }
    }

    override fun onCancelPointerInput() {
        pointerId = null
        isTap = false
        onGestureActiveChanged(false)
    }

    override fun onDetach() {
        onCancelPointerInput()
    }
}
