package com.nevoit.cirro.playback

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UnderlayLifecycleTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun coveredContentStopsCollectingWhileTheSheetContinuesAndResumesWithoutRecreation() {
        val covered = mutableStateOf(false)
        val updates = MutableStateFlow(0)
        var underlayOwner: LifecycleOwner? = null
        var underlayValue = -1
        var sheetValue = -1
        var disposals = 0
        compose.setContent {
            Column {
                UnderlayLifecycle(paused = covered.value) {
                    val owner = LocalLifecycleOwner.current
                    val value by updates.collectAsStateWithLifecycle()
                    DisposableEffect(Unit) { onDispose { disposals++ } }
                    SideEffect { underlayOwner = owner; underlayValue = value }
                    BasicText("underlay: $value")
                }
                val value by updates.collectAsStateWithLifecycle()
                SideEffect { sheetValue = value }
                BasicText("sheet: $value")
            }
        }
        compose.waitUntil { underlayValue == 0 && sheetValue == 0 }
        val original = underlayOwner
        compose.runOnIdle {
            assertEquals(Lifecycle.State.RESUMED, underlayOwner?.lifecycle?.currentState)
            covered.value = true
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(Lifecycle.State.CREATED, underlayOwner?.lifecycle?.currentState)
            updates.value = 1
        }
        compose.waitUntil { sheetValue == 1 }
        compose.runOnIdle {
            assertEquals(0, underlayValue)
            assertEquals(0, disposals)
            assertSame(original, underlayOwner)
            covered.value = false
        }
        compose.waitUntil { underlayValue == 1 }
        compose.runOnIdle {
            assertEquals(Lifecycle.State.RESUMED, underlayOwner?.lifecycle?.currentState)
            assertSame(original, underlayOwner)
            assertEquals(0, disposals)
        }
    }

    @Test
    fun anUncoveredChildCannotResumePastItsCoveredParent() {
        val outerCovered = mutableStateOf(false)
        val innerCovered = mutableStateOf(false)
        var outerOwner: LifecycleOwner? = null
        var innerOwner: LifecycleOwner? = null
        compose.setContent {
            UnderlayLifecycle(paused = outerCovered.value) {
                val owner = LocalLifecycleOwner.current
                SideEffect { outerOwner = owner }
                UnderlayLifecycle(paused = innerCovered.value) {
                    val childOwner = LocalLifecycleOwner.current
                    SideEffect { innerOwner = childOwner }
                }
            }
        }
        compose.runOnIdle { outerCovered.value = true }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(Lifecycle.State.CREATED, outerOwner?.lifecycle?.currentState)
            assertEquals(Lifecycle.State.CREATED, innerOwner?.lifecycle?.currentState)
            innerCovered.value = true
            outerCovered.value = false
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(Lifecycle.State.RESUMED, outerOwner?.lifecycle?.currentState)
            assertEquals(Lifecycle.State.CREATED, innerOwner?.lifecycle?.currentState)
            innerCovered.value = false
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(Lifecycle.State.RESUMED, innerOwner?.lifecycle?.currentState) }
    }
}
