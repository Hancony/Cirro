package com.nevoit.material.core.component

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModalBottomDialogStateTest {
    @Test
    fun dismiss_keeps_the_presentation_until_its_exit_finishes() {
        val state = ModalBottomDialogState(false)
        state.show()
        assertTrue(state.isOpen)
        assertTrue(state.isPresented)
        state.dismiss()
        assertFalse(state.isOpen)
        assertTrue(state.isPresented)
        assertTrue(state.finish(state.generation))
        assertFalse(state.isPresented)
    }

    @Test
    fun a_reopened_dialog_ignores_the_previous_exit_and_cancellation() {
        val state = ModalBottomDialogState(true)
        val previous = state.generation
        state.dismiss()
        state.show()
        assertFalse(state.finish(previous))
        state.cancel(previous)
        assertTrue(state.isOpen)
        assertTrue(state.isPresented)
        state.dismiss()
        assertTrue(state.finish(state.generation))
        assertFalse(state.isPresented)
    }

    @Test
    fun active_presentations_restore_after_configuration_changes() {
        val state = ModalBottomDialogState(false).apply { show() }
        val restored = restore(state)
        assertTrue(restored.isOpen)
        assertTrue(restored.isPresented)
        restored.dismiss()
        assertTrue(restored.finish(restored.generation))
    }

    @Test
    fun saving_during_an_exit_does_not_restore_a_closing_dialog() {
        val state = ModalBottomDialogState(true).apply { dismiss() }
        val restored = restore(state)
        assertFalse(restored.isOpen)
        assertFalse(restored.isPresented)
    }

    private fun restore(state: ModalBottomDialogState): ModalBottomDialogState {
        val scope = object : SaverScope { override fun canBeSaved(value: Any) = true }
        return with(ModalBottomDialogState.Saver) { restore(checkNotNull(scope.save(state)))!! }
    }
}
