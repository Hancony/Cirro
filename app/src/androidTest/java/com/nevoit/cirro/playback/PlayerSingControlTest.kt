package com.nevoit.cirro.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.nevoit.cirro.playback.sing.SingState
import com.nevoit.material.theme.MaterialTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerSingControlTest {
    @get:Rule val compose = createComposeRule()
    private var state by mutableStateOf(SingState())

    @Test
    fun openingExpandsThenCollapsesAndCollapsedTapCloses() {
        setContent()
        val control = compose.onNodeWithContentDescription("唱歌")
        control.performClick()
        compose.mainClock.advanceTimeBy(600)
        control.assertHeightIsEqualTo(128.dp)
        compose.runOnIdle { assertTrue(state.active) }
        compose.mainClock.advanceTimeBy(3_200)
        control.assertHeightIsEqualTo(128.dp)
        control.performClick()
        compose.runOnIdle { assertFalse(state.active) }
    }

    @Test
    fun collapsedDragExpandsWithoutJumpingToFingerAndResetsCollapseTimer() {
        state = SingState(active = true, vocalLevel = 0.4f)
        setContent()
        val control = compose.onNodeWithContentDescription("唱歌")
        compose.mainClock.advanceTimeBy(3_600)
        control.assertHeightIsEqualTo(128.dp)
        control.performTouchInput { down(Offset(centerX, height * 0.85f)) }
        compose.runOnIdle { assertEquals(0.4f, state.vocalLevel, 0.0001f) }
        control.performTouchInput { moveBy(Offset(0f, -height * 0.18f), 100) }
        compose.mainClock.advanceTimeBy(600)
        compose.runOnIdle { assertTrue(state.active) }
        control.assertHeightIsEqualTo(128.dp)
        val start = compose.runOnIdle { state.vocalLevel }
        control.performTouchInput { moveBy(Offset(0f, -20f), 100) }
        val raised = compose.runOnIdle {
            assertTrue(state.vocalLevel > start)
            state.vocalLevel
        }
        control.performTouchInput { moveBy(Offset(0f, 20f), 100) }
        compose.runOnIdle { assertEquals(start, state.vocalLevel, 0.002f) }
        assertTrue(raised < 0.7f)
        compose.mainClock.advanceTimeBy(4_000)
        control.assertHeightIsEqualTo(128.dp)
        control.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(2_000)
        control.assertHeightIsEqualTo(128.dp)
        compose.mainClock.advanceTimeBy(1_600)
        control.assertHeightIsEqualTo(128.dp)
        compose.runOnIdle { assertTrue(state.active) }
    }

    private fun setContent() {
        compose.mainClock.autoAdvance = false
        val background = ColorProducer { Color.DarkGray }
        val tint = ColorProducer { Color.White }
        compose.setContent {
            MaterialTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    SingControl(
                        state = state,
                        onActiveChange = { state = state.copy(active = it) },
                        onVocalLevelChange = { state = state.copy(vocalLevel = it) },
                        inputEnabled = true,
                        background = background,
                        tint = tint,
                    )
                }
            }
        }
    }
}
