package com.nevoit.material.core.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kyant.shapes.RoundedRectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PopupLayerAnimationTest {
    @get:Rule
    val compose = createComposeRule()

    private val panelColor = mutableStateOf(Color.Red)
    private val callerColor = mutableStateOf(Color.Green)
    private var panelDraws = 0
    private var closed = false
    private lateinit var dismiss: () -> Unit

    @Test
    fun revealFramesReuseStaticContentWhileContentChangesStillDraw() {
        setContent()
        advanceFrames(5)
        val before = compose.runOnIdle { panelDraws }
        assertTrue("Panel was never recorded", before > 0)
        advanceFrames(12)
        compose.runOnIdle {
            assertEquals("Reveal frames re-recorded static panel content", before, panelDraws)
            panelColor.value = Color.Blue
        }
        advanceFrames(2)
        compose.runOnIdle {
            assertTrue("Live panel content stopped updating", panelDraws > before)
        }
        advanceFrames(90)
        val center = compose.onNodeWithTag("panel").fetchSemanticsNode().boundsInRoot.center
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(Color.Blue, pixels[center.x.roundToInt(), center.y.roundToInt()])
    }

    @Test
    fun returningCallerUsesItsUpdatedColorThroughTheCachedReplay() {
        setContent()
        advanceFrames(90)
        val center = compose.onNodeWithTag("caller").fetchSemanticsNode().boundsInRoot.center
        compose.runOnIdle { dismiss() }
        advanceFrames(4)
        compose.onNodeWithTag("panel").assertDoesNotExist()
        compose.runOnIdle { callerColor.value = Color.Blue }
        advanceFrames(13)
        compose.runOnIdle { assertFalse("Return animation already finished", closed) }
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val returning = pixels[center.x.roundToInt(), center.y.roundToInt()]
        assertTrue("Cached replay retained the old caller color", returning.blue > 0.98f)
        assertTrue("Old caller color leaked into the return", returning.green < 0.02f)
        advanceFrames(90)
        compose.runOnIdle { assertTrue(closed) }
    }

    private fun setContent() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val caller = rememberPopupCaller(RoundedRectangle(12.dp))
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(40.dp).testTag("caller").popupCaller(caller)
                        .drawBehind { drawRect(callerColor.value) },
                )
                PopupLayer(
                    onDismissed = { closed = true },
                    scrimAlpha = 0f,
                    transition = PopupTransition.FromAnchor(
                        caller = caller,
                        // Keep both centres together so the return can be sampled before it ends.
                        offset = DpOffset(0.dp, (-30).dp),
                        handoffDistance = 1000f,
                    ),
                ) { onDismiss ->
                    SideEffect { dismiss = onDismiss }
                    Box(
                        Modifier.size(160.dp, 100.dp).testTag("panel").drawBehind {
                            panelDraws++
                            drawRect(panelColor.value)
                        },
                    )
                }
            }
        }
    }

    private fun advanceFrames(count: Int) {
        repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }
}
