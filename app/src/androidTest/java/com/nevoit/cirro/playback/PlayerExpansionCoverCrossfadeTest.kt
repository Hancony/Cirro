package com.nevoit.cirro.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.navigation.shape.DeviceCornerState
import com.nevoit.material.navigation.shape.LocalDeviceCorners
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlayerExpansionCoverCrossfadeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun independentArtworkCrossfadesAndCanBeInterruptedWhileThePageSleeps() {
        compose.mainClock.autoAdvance = false
        lateinit var expansion: PlayerExpansionState
        val artwork = PlayerStaticCoverArtwork(initialMotion = false).apply {
            show(ColorPainter(Color.Red), opaque = false, motion = false)
        }
        compose.setContent {
            val controller = remember { PlayerUiController() }
            val state = rememberPlayerExpansionState(controller, rememberColorProducer(Color.Black))
            val target = rememberGraphicsLayer()
            val coverContent: @Composable () -> Unit = remember {
                { PlayerCoverArtwork(artwork, state, target, small = false, thumbnail = null) }
            }
            SideEffect {
                expansion = state
                state.targetCoverLayer = target
                state.targetCoverContent = coverContent
                state.targetCoverTransparent = true
            }
            CompositionLocalProvider(LocalDeviceCorners provides remember { DeviceCornerState() }) {
                Box(Modifier.size(240.dp, 400.dp).testTag("viewport").onGloballyPositioned(state::onUnderlayPositioned)) {
                    Box(Modifier.align(Alignment.BottomCenter).size(200.dp, 56.dp)
                        .onGloballyPositioned(state::onSourcePositioned)) {
                        Box(Modifier.size(36.dp).onGloballyPositioned(state::onSourceCoverPositioned))
                    }
                    PlayerExpansion(state, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().background(Color.Black))
                        Box(Modifier.align(Alignment.Center).size(100.dp)
                            .onGloballyPositioned(state::onTargetCoverPositioned))
                    }
                }
            }
        }
        compose.runOnIdle {
            expansion.backgroundReady = true
            expansion.controller.onDrag(1f)
            expansion.takeOver()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { artwork.show(ColorPainter(Color.Blue), opaque = false, motion = false) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(80)
        var pixels = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        var center = pixels[pixels.width / 2, pixels.height / 2]
        assertTrue("Cover jumped instead of crossfading", center.red > 0.1f && center.blue > 0.1f)
        assertEquals(1f, center.red + center.blue, 0.03f)
        compose.runOnIdle {
            expansion.controller.onDragEnd(-2f)
            artwork.show(ColorPainter(Color.Green), opaque = false, motion = false)
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(80)
        pixels = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        center = pixels[pixels.width / 2, pixels.height / 2]
        assertTrue("Exit interrupted the cover's fade", center.green > 0.1f && center.red + center.blue > 0.1f)
        assertEquals(1f, center.red + center.green + center.blue, 0.03f)
        compose.mainClock.advanceTimeBy(400)
        pixels = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        assertEquals(1f, pixels[pixels.width / 2, pixels.height / 2].green, 0.01f)
    }

    @Test
    fun closingKeepsTheIndependentCoverLiveWhilePageControlsSleep() {
        lateinit var expansion: PlayerExpansionState
        val color = mutableStateOf(Color.Red)
        var pageDraws = 0
        var coverDraws = 0
        var underlayClicks = 0
        var pageClicks = 0
        compose.setContent {
            val controller = remember { PlayerUiController() }
            val state = rememberPlayerExpansionState(controller, rememberColorProducer(Color.Black))
            val target = rememberGraphicsLayer()
            val coverContent: @Composable () -> Unit = remember {
                {
                    Box(Modifier.fillMaxSize().drawWithContent {
                        val current = color.value
                        coverDraws++
                        target.record { drawRect(current) }
                    })
                }
            }
            SideEffect {
                expansion = state
                state.targetCoverLayer = target
                state.targetCoverContent = coverContent
                state.targetCoverOpaque = true
            }
            CompositionLocalProvider(LocalDeviceCorners provides remember { DeviceCornerState() }) {
                Box(Modifier.size(240.dp, 400.dp).testTag("viewport").onGloballyPositioned(state::onUnderlayPositioned)) {
                    Box(Modifier.fillMaxSize().clickable { underlayClicks++ })
                    Box(Modifier.align(Alignment.BottomCenter).size(200.dp, 56.dp)
                        .onGloballyPositioned(state::onSourcePositioned)) {
                        Box(Modifier.size(36.dp).onGloballyPositioned(state::onSourceCoverPositioned))
                    }
                    PlayerExpansion(state, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().clickable { pageClicks++ }.drawWithContent {
                            pageDraws++
                            drawRect(Color.Black)
                            drawContent()
                        })
                        Box(Modifier.align(Alignment.Center).size(100.dp)
                            .onGloballyPositioned(state::onTargetCoverPositioned))
                    }
                }
            }
        }
        compose.runOnIdle {
            expansion.backgroundReady = true
            expansion.controller.onDrag(1f)
            expansion.takeOver()
        }
        compose.waitForIdle()
        compose.runOnIdle { expansion.controller.onDragEnd(-2f) }
        compose.waitForIdle()
        var sleepingPageDraws = 0
        var previousCoverDraws = 0
        compose.runOnIdle {
            assertTrue(expansion.controller.isClosing)
            sleepingPageDraws = pageDraws
            previousCoverDraws = coverDraws
            color.value = Color.Blue
        }
        val pixels = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        assertEquals(1f, pixels[pixels.width / 2, pixels.height / 2].blue, 0.01f)
        compose.onNodeWithTag("viewport").performTouchInput { click(center) }
        compose.runOnIdle {
            assertTrue(coverDraws > previousCoverDraws)
            assertEquals(sleepingPageDraws, pageDraws)
            assertEquals(0, pageClicks)
            assertEquals(1, underlayClicks)
        }
    }

    @Test
    fun aStaleMiniCoverCannotShowThroughStaticCoverCrossfadesWhileOpeningOrExpanded() {
        lateinit var expansion: PlayerExpansionState
        val mix = mutableFloatStateOf(0f)
        compose.setContent {
            val controller = remember { PlayerUiController() }
            val state = rememberPlayerExpansionState(controller, rememberColorProducer(Color.Black))
            val target = rememberGraphicsLayer()
            SideEffect {
                expansion = state
                state.targetCoverLayer = target
                state.targetCoverBackground = Color.Black
            }
            CompositionLocalProvider(LocalDeviceCorners provides remember { DeviceCornerState() }) {
                Box(Modifier.size(240.dp, 400.dp).testTag("viewport").onGloballyPositioned(state::onUnderlayPositioned)) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).size(200.dp, 56.dp)
                            .onGloballyPositioned(state::onSourcePositioned)
                    ) {
                        Box(
                            Modifier.size(36.dp).onGloballyPositioned(state::onSourceCoverPositioned)
                                .drawWithContent {
                                    state.sourceCoverLayer.record { drawRect(Color.Green) }
                                }
                        )
                    }
                    PlayerExpansion(state, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().background(Color.Black))
                        Box(
                            Modifier.align(Alignment.Center).size(100.dp)
                                .onGloballyPositioned(state::onTargetCoverPositioned)
                                .drawWithContent {
                                    val progress = mix.floatValue
                                    target.record {
                                        drawRect(Color.Red, alpha = 1f - progress)
                                        drawRect(Color.Blue, alpha = progress)
                                    }
                                    state.targetCoverOpaque = progress == 0f || progress == 1f
                                }
                        )
                    }
                }
            }
        }
        compose.runOnIdle {
            expansion.backgroundReady = true
            expansion.controller.onDrag(1f)
            expansion.takeOver()
        }
        for (opening in listOf(0.5f, 1f)) {
            compose.runOnIdle { expansion.controller.onDrag(opening - expansion.controller.progress) }
            for (progress in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                compose.runOnIdle { mix.floatValue = progress }
                val pixels = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
                val center = pixels[pixels.width / 2, pixels.height / 2]
                assertEquals("Stale mini cover leaked at $opening / $progress", 0f, center.green, 0.01f)
                assertTrue("Missing both static covers at $opening / $progress", center.red + center.blue > 0.5f)
            }
        }
    }
}
