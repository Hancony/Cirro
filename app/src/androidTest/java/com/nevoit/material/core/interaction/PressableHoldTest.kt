package com.nevoit.material.core.interaction

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PressableHoldTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun shortPressStillClicksAndDoesNotStartAHold() {
        var clicks = 0
        val holds = mutableListOf<Boolean>()
        compose.setContent {
            Box(Modifier.size(80.dp).testTag("next").pressable(
                onClick = { clicks++ }, onLongPressChange = { holds += it },
            ))
        }
        compose.onNodeWithTag("next").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, clicks)
            assertEquals(emptyList<Boolean>(), holds)
        }
    }

    @Test
    fun longPressEndsOnReleaseWithoutClicking() {
        var clicks = 0
        val holds = mutableListOf<Boolean>()
        compose.setContent {
            Box(Modifier.size(80.dp).testTag("next").pressable(
                onClick = { clicks++ }, onLongPressChange = { holds += it },
            ))
        }
        compose.onNodeWithTag("next").performTouchInput { down(center) }
        compose.waitUntil(3_000L) { holds.isNotEmpty() }
        compose.onNodeWithTag("next").performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(listOf(true, false), holds)
            assertEquals(0, clicks)
        }
    }

    @Test
    fun draggingOutsideCancelsAnActiveHold() {
        var clicks = 0
        val holds = mutableListOf<Boolean>()
        compose.setContent {
            Box(Modifier.size(80.dp).testTag("next").pressable(
                onClick = { clicks++ }, onLongPressChange = { holds += it },
            ))
        }
        compose.onNodeWithTag("next").performTouchInput { down(center) }
        compose.waitUntil(3_000L) { holds.isNotEmpty() }
        compose.onNodeWithTag("next").performTouchInput { moveTo(Offset(-1f, -1f)); up() }
        compose.runOnIdle {
            assertEquals(listOf(true, false), holds)
            assertEquals(0, clicks)
        }
    }

    @Test
    fun removingTheButtonEndsTheActiveHold() {
        val shown = mutableStateOf(true)
        val holds = mutableListOf<Boolean>()
        compose.setContent {
            if (shown.value) Box(Modifier.size(80.dp).testTag("next").pressable(
                onClick = {}, onLongPressChange = { holds += it },
            ))
        }
        compose.onNodeWithTag("next").performTouchInput { down(center) }
        compose.waitUntil(3_000L) { holds.isNotEmpty() }
        compose.runOnIdle { shown.value = false }
        compose.runOnIdle { assertEquals(listOf(true, false), holds) }
    }
}
