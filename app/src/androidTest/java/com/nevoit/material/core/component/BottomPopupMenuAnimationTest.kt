package com.nevoit.material.core.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kyant.shapes.RoundedRectangle
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.core.interaction.DimIndication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class BottomPopupMenuAnimationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun submenuDimsTheRetainedParentAndOutsideTapReturnsBeforeDismissal() {
        var choosing by mutableStateOf(false)
        var parentClicks = 0
        var rememberedParent: Any? = null
        lateinit var childScope: BottomPopupMenuScope
        compose.setContent {
            BottomPopupMenuHost(
                modifier = Modifier.background(Color.Black),
                containerColor = { Color.Red },
            ) {
                BottomPopupMenu(
                    menuContent = {
                        rememberedParent = remember { Any() }
                        Submenu(choosing, onDismiss = { choosing = false }) {
                            childScope = this
                            Box(Modifier.fillMaxWidth().height(300.dp).background(Color.Blue).testTag("child"))
                        }
                        Box(
                            Modifier.fillMaxWidth().height(240.dp).background(Color.Green)
                                .testTag("parent").clickable { parentClicks++ },
                        )
                    },
                ) { open ->
                    Box(Modifier.size(40.dp).testTag("caller").clickable(onClick = open))
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("caller").performClick()
        advanceFrames(90)
        val originalParent = rememberedParent
        compose.runOnIdle { choosing = true }
        advanceFrames(90)
        compose.onNodeWithTag("parent").assertDoesNotExist()
        val bounds = compose.onNodeWithTag("child").fetchSemanticsNode().boundsInRoot
        val exposedParent = Offset(bounds.center.x, bounds.top - with(compose.density) { 8.dp.toPx() })
        val image = compose.onRoot().captureToImage().toPixelMap()
        val dimmed = image[exposedParent.x.roundToInt(), exposedParent.y.roundToInt()]
        assertEquals(0.8f, dimmed.green, 0.03f)
        assertEquals(1f, dimmed.alpha, 0.01f)

        compose.onRoot().performTouchInput { click(exposedParent) }
        advanceFrames(2)
        compose.onNodeWithTag("child").assertDoesNotExist()
        compose.onNodeWithTag("parent").assertExists()
        assertSame(originalParent, rememberedParent)
        assertEquals(0, parentClicks)
        compose.onNodeWithTag("parent").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, parentClicks) }
        advanceFrames(90)
        val restored = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(1f, restored[exposedParent.x.roundToInt(), bounds.bottom.roundToInt() - 20].green, 0.02f)

        compose.runOnIdle { choosing = true }
        advanceFrames(90)
        compose.runOnIdle { childScope.dismiss() }
        advanceFrames(90)
        compose.onNodeWithTag("parent").assertDoesNotExist()
        compose.onNodeWithTag("child").assertDoesNotExist()
        compose.onNodeWithContentDescription("关闭菜单").assertDoesNotExist()
    }

    @Test
    fun audioOutputCallerReturnsAfterItsAlphaIndicationHasReleased() {
        assertCallerReleaseIsReplayed(alphaIndication = true)
    }

    @Test
    fun callerReturnsAfterItsDimIndicationHasReleased() {
        assertCallerReleaseIsReplayed(alphaIndication = false)
    }

    private fun assertCallerReleaseIsReplayed(alphaIndication: Boolean) {
        lateinit var menu: BottomPopupMenuScope
        compose.setContent {
            BottomPopupMenuHost(
                modifier = Modifier.background(Color.Black),
                containerColor = { Color.Red },
                scrimColor = Color.Transparent,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BottomPopupMenu(
                        modifier = Modifier.size(28.dp).wrapContentSize(Alignment.Center, unbounded = true),
                        callerShape = RoundedRectangle(14.dp),
                        callerContainerColor = { Color.Transparent },
                        callerHandoffDistance = 1000f,
                        menuContent = {
                            menu = this
                            Box(Modifier.fillMaxWidth().height(200.dp))
                        },
                    ) { open ->
                        Box(
                            Modifier.size(28.dp).wrapContentSize(Alignment.Center, unbounded = true)
                                .requiredSize(56.dp).testTag("caller")
                                .clickable(
                                    interactionSource = null,
                                    indication = if (alphaIndication) AlphaIndication()
                                        else DimIndication(color = Color.Black, maxAlpha = 0.5f),
                                    onClick = open,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(24.dp).background(Color.Green))
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        val center = compose.onNodeWithTag("caller").fetchSemanticsNode().boundsInRoot.center
        compose.onNodeWithTag("caller").performTouchInput { down(this.center) }
        advanceFrames(20)
        val pressed = compose.onRoot().captureToImage().toPixelMap()
        val pressedGreen = pressed[center.x.roundToInt(), center.y.roundToInt()].green
        assertTrue("The opening press never became visible", pressedGreen in 0.45f..0.55f)
        compose.onNodeWithTag("caller").performTouchInput { up() }
        advanceFrames(90)
        compose.runOnIdle { menu.dismiss() }
        advanceFrames(17)
        val returning = compose.onRoot().captureToImage().toPixelMap()
        var brightestGreen = 0f
        for (y in 0 until returning.height) for (x in 0 until returning.width) {
            brightestGreen = maxOf(brightestGreen, returning[x, y].green)
        }
        assertTrue("Return replayed the opening press instead of the released caller", brightestGreen > 0.98f)
        advanceFrames(90)
    }

    @Test
    fun changedCallerRemainsVisibleDuringExitBeforeTheOriginalButtonReturns() {
        lateinit var menu: BottomPopupMenuScope
        var sharing by mutableStateOf(true)
        compose.setContent {
            BottomPopupMenuHost(
                modifier = Modifier.background(Color.Black),
                containerColor = { Color.Red },
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BottomPopupMenu(
                        modifier = Modifier.size(28.dp).wrapContentSize(Alignment.Center, unbounded = true),
                        callerShape = RoundedRectangle(20.dp),
                        callerContainerColor = { Color.Transparent },
                        callerContentKey = sharing,
                        menuContent = {
                            menu = this
                            Box(Modifier.fillMaxWidth().height(200.dp))
                        },
                    ) { open ->
                        Box(
                            Modifier.size(if (sharing) 40.dp else 28.dp)
                                .wrapContentSize(Alignment.Center, unbounded = true)
                                .requiredSize(56.dp).testTag("caller").clickable(onClick = open),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(24.dp).background(if (sharing) Color.Green else Color.Blue))
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("caller").performClick()
        advanceFrames(90)
        compose.runOnIdle { sharing = false; menu.dismiss() }
        advanceFrames(6)
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        var bluePixels = 0
        var greenPixels = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val color = pixels[x, y]
            if (color.blue > 0.1f && color.green < 0.05f) bluePixels++
            if (color.green > 0.1f && color.blue < 0.05f) greenPixels++
        }
        assertTrue("Exit replay lost the updated caller", bluePixels > 0)
        assertEquals("Exit replay retained the old caller", 0, greenPixels)
        advanceFrames(90)
    }

    @Test
    fun openingWithAnAttachmentKeepsTheCallerAlignedAndTheAttachmentOutsideTheReveal() {
        lateinit var menu: BottomPopupMenuScope
        var attachedClicks = 0
        compose.setContent {
            Box(Modifier.fillMaxSize().padding(start = 17.dp, top = 31.dp)) {
                BottomPopupMenuHost(
                    modifier = Modifier.background(Color.Black),
                    containerColor = { Color.Red },
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        BottomPopupMenu(
                            callerShape = RoundedRectangle(14.dp),
                            callerContainerColor = { Color.Transparent },
                            attachment = BottomPopupMenuAttachment {
                                Box(Modifier.fillMaxWidth().height(56.dp).background(Color.Blue)
                                    .testTag("attachment").clickable { attachedClicks++ })
                            },
                            menuContent = {
                                menu = this
                                Box(Modifier.fillMaxWidth().height(200.dp).testTag("panel"))
                            },
                        ) { open ->
                            Box(
                                Modifier.size(28.dp).wrapContentSize(Alignment.Center, unbounded = true)
                                    .requiredSize(56.dp).testTag("caller").clickable(onClick = open),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(Modifier.size(12.dp).background(Color.Green).testTag("glyph"))
                            }
                        }
                    }
                }
            }
        }
        val original = compose.onNodeWithTag("glyph").fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("caller").performClick()
        advanceFrames(1)
        val first = compose.onRoot().captureToImage().toPixelMap()
        var greenPixels = 0
        for (y in 0 until first.height) for (x in 0 until first.width) {
            val color = first[x, y]
            if (color.green > 0.9f && color.red < 0.1f && color.blue < 0.1f) {
                greenPixels++
                assertTrue("Caller flashed away from its opening anchor at ($x,$y)",
                    x >= original.left - 2 && x <= original.right + 2 &&
                        y >= original.top - 2 && y <= original.bottom + 2)
            }
        }
        assertTrue("Opening lost both the caller and its replay", greenPixels > 0)
        advanceFrames(90)
        val attached = compose.onNodeWithTag("attachment").fetchSemanticsNode().boundsInRoot
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(Color.Blue, pixels[attached.center.x.roundToInt(), attached.center.y.roundToInt()])
        compose.onNodeWithTag("attachment").performClick()
        compose.runOnIdle { assertEquals(1, attachedClicks); menu.dismiss() }
        advanceFrames(2)
        compose.onNodeWithTag("attachment").assertDoesNotExist()
        compose.onNodeWithTag("panel").assertDoesNotExist()
        advanceFrames(90)
    }

    @Test
    fun surfaceStaysOpaqueWhileContentKeepsItsSizeAndCallerReturnsAfterExit() {
        compose.setContent {
            BottomPopupMenuHost(
                modifier = Modifier.background(Color.Black),
                containerColor = { Color.Red },
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BottomPopupMenu(
                        shape = RoundedRectangle(24.dp),
                        callerShape = RoundedRectangle(20.dp),
                        callerContainerColor = { Color.Red },
                        menuContent = {
                            Box(
                                Modifier.fillMaxWidth().height(200.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(Modifier.size(48.dp, 24.dp).background(Color.Green).testTag("content"))
                            }
                        },
                    ) { open ->
                        Box(Modifier.size(40.dp).background(Color.Red).testTag("caller").clickable(onClick = open))
                    }
                }
            }
        }
        val callerCenter = compose.onNodeWithTag("caller").fetchSemanticsNode().boundsInRoot.center
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("caller").performClick()
        advanceFrames(5)
        val firstContentBounds = compose.onNodeWithTag("content").fetchSemanticsNode().boundsInRoot
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val surfaceSample = firstContentBounds.center + Offset(0f, with(compose.density) { 30.dp.toPx() })
        val surface = pixels[surfaceSample.x.roundToInt(), surfaceSample.y.roundToInt()]
        assertEquals(1f, surface.red, 0.02f)
        assertEquals(0f, surface.green, 0.02f)
        assertEquals(0f, surface.blue, 0.02f)
        val originalCaller = pixels[callerCenter.x.roundToInt(), callerCenter.y.roundToInt()]
        assertEquals(0f, originalCaller.red, 0.02f)

        advanceFrames(5)
        val laterContentBounds = compose.onNodeWithTag("content").fetchSemanticsNode().boundsInRoot
        assertEquals(firstContentBounds.width, laterContentBounds.width, 0.01f)
        assertEquals(firstContentBounds.height, laterContentBounds.height, 0.01f)
        assertEquals(with(compose.density) { 48.dp.toPx() }, laterContentBounds.width, 0.01f)

        advanceFrames(90)
        compose.onNodeWithContentDescription("关闭菜单").performClick()
        advanceFrames(2)
        compose.onNodeWithTag("content").assertDoesNotExist()
        advanceFrames(90)
        val restored = compose.onRoot().captureToImage().toPixelMap()
        assertTrue(restored[callerCenter.x.roundToInt(), callerCenter.y.roundToInt()].red > 0.98f)
    }

    @Test
    fun returnMovesBehindPageSiblingsBeforeNavigationActionWhileSpringKeepsDrawing() {
        lateinit var menu: BottomPopupMenuScope
        var navigated = false
        var pageTranslation by mutableFloatStateOf(0f)
        compose.setContent {
            BottomPopupMenuHost(
                modifier = Modifier.background(Color.Black),
                scrimColor = Color.Transparent,
                containerColor = { Color.Red },
            ) {
                Box(Modifier.fillMaxSize().graphicsLayer { translationX = pageTranslation }) {
                    BottomPopupMenu(
                        modifier = Modifier.align(Alignment.Center),
                        shape = RoundedRectangle(24.dp),
                        callerShape = RoundedRectangle(20.dp),
                        callerContainerColor = { Color.Red },
                        callerHandoffDistance = 1000f,
                        menuContent = {
                            menu = this
                            Box(Modifier.fillMaxWidth().height(200.dp))
                        },
                    ) { open ->
                        Box(Modifier.size(40.dp).background(Color.Red).testTag("caller").clickable(onClick = open))
                    }
                    Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f).background(Color.Green))
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("caller").performClick()
        advanceFrames(90)
        val expanded = compose.onRoot().captureToImage().toPixelMap()
        val y = expanded.height - with(compose.density) { 80.dp.roundToPx() }
        assertTrue(expanded[expanded.width * 3 / 4, y].red > 0.98f)
        compose.runOnIdle {
            menu.dismissThen(0) {
                navigated = true
                pageTranslation = with(compose.density) { 24.dp.toPx() }
            }
        }
        advanceFrames(3)
        compose.runOnIdle { assertTrue(navigated) }
        val returning = compose.onRoot().captureToImage().toPixelMap()
        // The shared return is still visible on the left, while a later page sibling covers the right.
        assertTrue(returning[returning.width / 4, y].red > 0.98f)
        assertTrue(returning[returning.width * 3 / 4, y].green > 0.98f)
        advanceFrames(90)
    }

    @Test
    fun returnStaysAlignedAfterOverscrollReachesZeroAndOnTheNextOpening() {
        lateinit var hostCoordinates: LayoutCoordinates
        lateinit var callerCoordinates: LayoutCoordinates
        lateinit var menu: BottomPopupMenuScope
        var pageTranslation by mutableFloatStateOf(0f)
        var handedOff = false
        compose.setContent {
            BottomPopupMenuHost(
                modifier = Modifier.background(Color.Black).onGloballyPositioned { hostCoordinates = it },
                scrimColor = Color.Transparent,
                containerColor = { Color.Red },
            ) {
                Box(Modifier.fillMaxSize().graphicsLayer { translationY = pageTranslation }) {
                    BottomPopupMenu(
                        modifier = Modifier.align(Alignment.Center).onGloballyPositioned { callerCoordinates = it },
                        shape = RoundedRectangle(24.dp),
                        callerShape = RoundedRectangle(20.dp),
                        callerContainerColor = { Color.Red },
                        menuContent = {
                            menu = this
                            Box(Modifier.fillMaxWidth().height(200.dp))
                        },
                    ) { open ->
                        Box(Modifier.size(40.dp).background(Color.Red).testTag("caller").clickable(onClick = open))
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        repeat(2) { attempt ->
            compose.onNodeWithTag("caller").performClick()
            advanceFrames(90)
            compose.runOnIdle {
                handedOff = false
                menu.dismissThen(0) { handedOff = true }
                if (attempt == 0) pageTranslation = with(compose.density) { 80.dp.toPx() }
            }
            advanceFrames(1)
            if (attempt == 0) {
                compose.runOnIdle {
                    // Hit testing can populate an ancestor layer's inverse while it is stretched.
                    callerCoordinates.transformFrom(hostCoordinates, Matrix())
                    pageTranslation = 0f
                }
                advanceFrames(1)
                compose.runOnIdle { callerCoordinates.transformFrom(hostCoordinates, Matrix()) }
            }
            repeat(90) { if (!handedOff) advanceFrames(1) }
            compose.runOnIdle { assertTrue(handedOff) }
            val center = compose.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "菜单"),
            ).fetchSemanticsNode().boundsInRoot.center
            val pixels = compose.onRoot().captureToImage().toPixelMap()
            assertTrue(pixels[center.x.roundToInt(), center.y.roundToInt()].red > 0.98f)
            advanceFrames(90)
        }
    }

    private fun advanceFrames(count: Int) {
        repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }
}
