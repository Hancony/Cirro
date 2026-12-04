package com.nevoit.material.core.interaction

import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// clickable defers the press by TapIndicationDelay whenever an ancestor gesture is still waiting for
// its slop, which is exactly what a page-wide drag is: the button lights up a beat after the finger.
// This presses on the down event instead, and lets the drag end it with a cancel.
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role? = null,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = LocalIndication.current,
    onLongPressChange: ((Boolean) -> Unit)? = null,
): Modifier {
    val source = remember(interactionSource) {
        interactionSource ?: MutableInteractionSource()
    }
    return this
        .indication(source, indication)
        .then(PressableElement(source, enabled, onClick, onLongPressChange, LocalViewConfiguration.current.longPressTimeoutMillis))
        .semantics(mergeDescendants = true) {
            // The semantics key is non-null; assigning null would throw at read time.
            role?.let { this.role = it }
            if (enabled) {
                this.onClick(label = onClickLabel) {
                    onClick()
                    true
                }
            } else {
                disabled()
            }
        }
}

private class PressableElement(
    private val interactionSource: MutableInteractionSource,
    private val enabled: Boolean,
    private val onClick: () -> Unit,
    private val onLongPressChange: ((Boolean) -> Unit)?,
    private val longPressTimeoutMillis: Long,
) : ModifierNodeElement<PressableNode>() {

    override fun create() = PressableNode(interactionSource, enabled, onClick, onLongPressChange, longPressTimeoutMillis)

    override fun update(node: PressableNode) {
        if (node.interactionSource !== interactionSource) node.cancelPress()
        if (node.enabled && !enabled) node.cancelPress()
        if (node.onLongPressChange !== onLongPressChange) node.cancelPress()
        node.interactionSource = interactionSource
        node.enabled = enabled
        node.onClick = onClick
        node.onLongPressChange = onLongPressChange
        node.longPressTimeoutMillis = longPressTimeoutMillis
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PressableElement) return false
        return interactionSource == other.interactionSource &&
            enabled == other.enabled &&
            onClick === other.onClick &&
            onLongPressChange === other.onLongPressChange &&
            longPressTimeoutMillis == other.longPressTimeoutMillis
    }

    override fun hashCode(): Int {
        var result = interactionSource.hashCode()
        result = 31 * result + enabled.hashCode()
        result = 31 * result + onClick.hashCode()
        result = 31 * result + (onLongPressChange?.hashCode() ?: 0)
        result = 31 * result + longPressTimeoutMillis.hashCode()
        return result
    }

    // Named so the layout inspector shows the modifier instead of the element's class name.
    override fun InspectorInfo.inspectableProperties() {
        name = "pressable"
        properties["enabled"] = enabled
        properties["interactionSource"] = interactionSource
        properties["onClick"] = onClick
        properties["onLongPressChange"] = onLongPressChange
    }
}

private class PressableNode(
    var interactionSource: MutableInteractionSource,
    var enabled: Boolean,
    var onClick: () -> Unit,
    var onLongPressChange: ((Boolean) -> Unit)?,
    var longPressTimeoutMillis: Long,
) : Modifier.Node(), PointerInputModifierNode {

    private var press: PressInteraction.Press? = null
    private var down: PointerInputChange? = null
    private var longPressJob: Job? = null
    private var longPressed = false

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        when (pass) {
            PointerEventPass.Main -> handleMain(pointerEvent, bounds)
            // Ancestors are dispatched after this node on Main, so their consumption only lands here.
            PointerEventPass.Final -> {
                if (down != null && pointerEvent.changes.any { it.isConsumed && it !== down }) {
                    cancelPress()
                }
            }
            else -> Unit
        }
    }

    override fun onCancelPointerInput() = cancelPress()

    override fun onDetach() {
        cancelPress()
        super.onDetach()
    }

    fun cancelPress() {
        down = null
        finishLongPress()
        val interaction = press ?: return
        press = null
        interactionSource.tryEmit(PressInteraction.Cancel(interaction))
    }

    private fun finishLongPress(): Boolean {
        longPressJob?.cancel()
        longPressJob = null
        val wasLongPressed = longPressed
        longPressed = false
        if (wasLongPressed) onLongPressChange?.invoke(false)
        return wasLongPressed
    }

    private fun handleMain(pointerEvent: PointerEvent, bounds: IntSize) {
        if (down == null) {
            if (!enabled) return
            val change = pointerEvent.changes.firstOrNull {
                !it.isConsumed && !it.previousPressed && it.pressed
            } ?: return
            // Claiming the down keeps an ancestor clickable from pressing along with us.
            change.consume()
            down = change
            val interaction = PressInteraction.Press(change.position)
            press = interaction
            interactionSource.tryEmit(interaction)
            if (onLongPressChange != null) {
                longPressJob = coroutineScope.launch {
                    delay(longPressTimeoutMillis)
                    if (enabled && press === interaction) {
                        longPressed = true
                        onLongPressChange?.invoke(true)
                    }
                }
            }
            return
        }

        if (pointerEvent.changes.all { !it.isConsumed && it.previousPressed && !it.pressed }) {
            val interaction = press
            press = null
            down = null
            val wasLongPressed = finishLongPress()
            pointerEvent.changes[0].consume()
            if (interaction != null) interactionSource.tryEmit(PressInteraction.Release(interaction))
            if (enabled && !wasLongPressed) onClick()
            return
        }

        if (pointerEvent.changes.any { it.isConsumed || it.isOutside(bounds) }) cancelPress()
    }
}

// Pressing and dragging off the button gives up the click, the way clickable does.
private fun PointerInputChange.isOutside(bounds: IntSize): Boolean =
    pressed && (
        position.x < 0f || position.y < 0f ||
            position.x > bounds.width.toFloat() || position.y > bounds.height.toFloat()
        )
