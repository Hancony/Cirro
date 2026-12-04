package com.nevoit.material.core.component

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nevoit.material.navigation.shape.DeviceCornerState
import com.nevoit.material.navigation.shape.LocalDeviceCorners
import com.nevoit.material.theme.MaterialTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModalBottomDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun exit_replays_the_visible_content_until_the_animation_finishes() {
        var closed = 0
        var marginPx = 0
        compose.setContent {
            marginPx = with(LocalDensity.current) { 8.dp.roundToPx() }
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    Box(Modifier.size(280.dp, 480.dp).background(Color.Magenta).testTag("viewport")) {
                        TestModalBottomDialog(onDismissed = { closed++ }) { dismiss ->
                            Text(
                                "开始退出",
                                modifier = Modifier.fillMaxWidth().height(160.dp).background(Color.Yellow)
                                    .clickable(onClick = dismiss),
                            )
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("开始退出").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(48)
        val exiting = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        assertEquals(Color.Yellow, exiting[exiting.width / 2, exiting.height - marginPx - 2])
        compose.runOnIdle { assertEquals(0, closed) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.runOnIdle { assertEquals(1, closed) }
        val finished = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        assertEquals(Color.Magenta, finished[finished.width / 2, finished.height - marginPx - 2])
    }

    @Test
    fun a_new_request_can_open_through_the_exiting_panel_without_being_closed_by_it() {
        val openings = mutableStateOf(1)
        var closed = 0
        lateinit var state: ModalBottomDialogState
        compose.setContent {
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    state = rememberModalBottomDialogState(initiallyOpen = true)
                    ModalBottomDialogHost(Modifier.size(280.dp, 480.dp).testTag("viewport")) {
                        Box(Modifier.fillMaxSize().clickable { openings.value++; state.show() })
                        ModalBottomDialog(state = state, onDismissed = { closed++ }) { dismiss ->
                            Text(
                                "dialog-${openings.value}",
                                modifier = Modifier.fillMaxWidth().height(80.dp).clickable(onClick = dismiss),
                            )
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("dialog-1").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("viewport").performTouchInput {
            click(Offset(center.x, height - 40.dp.toPx()))
        }
        compose.runOnIdle { assertEquals(2, openings.value) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("dialog-2").assertIsDisplayed()
        compose.runOnIdle { assertTrue(state.isOpen); assertEquals(0, closed) }
    }

    @Test
    fun overlay_stays_fixed_and_clickable_while_content_scrolls() {
        var dismissed = 0
        compose.setContent {
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    Box(Modifier.size(280.dp, 480.dp)) {
                        TestModalBottomDialog(
                            onDismissed = { dismissed++ },
                            overlay = { dismiss ->
                                Text(
                                    "关闭测试弹层",
                                    modifier = Modifier.align(Alignment.TopStart).height(48.dp)
                                        .testTag("fixed-overlay").clickable(onClick = dismiss),
                                )
                            },
                        ) {
                            repeat(100) { index ->
                                Box(Modifier.fillMaxWidth().height(56.dp).testTag("overlay-row-$index"))
                            }
                        }
                    }
                }
            }
        }
        val before = compose.onNodeWithTag("fixed-overlay").getUnclippedBoundsInRoot()
        compose.onNodeWithTag("overlay-row-99").performScrollTo().assertIsDisplayed()
        assertEquals(before, compose.onNodeWithTag("fixed-overlay").getUnclippedBoundsInRoot())
        compose.onNodeWithTag("fixed-overlay").performClick()
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test
    fun plain_column_content_automatically_scrolls_without_squeezing_the_last_row() {
        compose.setContent {
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    Box(Modifier.size(280.dp, 480.dp)) {
                        TestModalBottomDialog(onDismissed = {}) {
                            Spacer(Modifier.height(72.dp))
                            Column(Modifier.fillMaxWidth()) {
                                repeat(100) { index ->
                                    Box(Modifier.fillMaxWidth().height(56.dp).testTag("row-$index"))
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("row-0").assertHeightIsEqualTo(56.dp)
        compose.onNodeWithTag("row-99").performScrollTo().assertIsDisplayed().assertHeightIsEqualTo(56.dp)
    }

    @Test
    fun viewport_resize_enables_scroll_only_when_needed_and_preserves_content_state() {
        val viewportHeight = mutableStateOf(480.dp)
        var contentState: Any? = null
        compose.setContent {
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    Box(Modifier.size(280.dp, viewportHeight.value)) {
                        TestModalBottomDialog(onDismissed = {}) {
                            contentState = remember { Any() }
                            repeat(4) { index ->
                                Box(Modifier.fillMaxWidth().height(56.dp).testTag("resize-row-$index"))
                            }
                        }
                    }
                }
            }
        }
        val originalState = compose.runOnIdle { contentState }
        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        compose.onNode(isDialog()).getUnclippedBoundsInRoot().let {
            assertEquals(224f, (it.bottom - it.top).value, 0.5f)
        }
        compose.runOnIdle { viewportHeight.value = 160.dp }
        compose.onAllNodes(hasScrollAction()).assertCountEquals(1)
        compose.onNodeWithTag("resize-row-3").performScrollTo().assertHeightIsEqualTo(56.dp)
        compose.runOnIdle { assertSame(originalState, contentState) }
        compose.runOnIdle { viewportHeight.value = 480.dp }
        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        compose.onNodeWithTag("resize-row-0").assertIsDisplayed().assertHeightIsEqualTo(56.dp)
        compose.runOnIdle { assertSame(originalState, contentState) }
    }

    @Test
    fun entrance_waits_for_first_placement_even_if_content_was_measured_earlier() {
        compose.mainClock.autoAdvance = false
        val allowPlacement = mutableStateOf(false)
        var firstContentTop: Float? = null
        var viewportBottom = 0f
        var marginPx = 0f
        compose.setContent {
            marginPx = with(LocalDensity.current) { 8.dp.toPx() }
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    Box(
                        Modifier.size(280.dp, 480.dp)
                            .onGloballyPositioned { viewportBottom = it.positionInRoot().y + it.size.height }
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    if (allowPlacement.value) placeable.placeRelative(0, 0)
                                }
                            },
                    ) {
                        TestModalBottomDialog(onDismissed = {}) {
                            Spacer(
                                Modifier.fillMaxWidth().height(120.dp).onGloballyPositioned {
                                    if (firstContentTop == null) firstContentTop = it.positionInRoot().y
                                },
                            )
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle {
            assertEquals(null, firstContentTop)
            allowPlacement.value = true
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(firstContentTop != null)
            assertTrue(firstContentTop!! >= viewportBottom - marginPx - 1f)
        }
        compose.mainClock.advanceTimeBy(1_000)
    }

    @Test
    fun wraps_changing_content_and_keeps_the_screen_margin() {
        val contentHeight = mutableStateOf(60.dp)
        compose.setContent {
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    Box(Modifier.size(280.dp, 480.dp).testTag("viewport")) {
                        TestModalBottomDialog(onDismissed = {}) {
                            Spacer(Modifier.fillMaxWidth().height(contentHeight.value))
                        }
                    }
                }
            }
        }
        val viewport = compose.onNodeWithTag("viewport").getUnclippedBoundsInRoot()
        val initial = compose.onNode(isDialog()).getUnclippedBoundsInRoot()
        assertEquals(8.dp.value, (initial.left - viewport.left).value, 0.5f)
        assertEquals(8.dp.value, (viewport.right - initial.right).value, 0.5f)
        assertEquals(8.dp.value, (viewport.bottom - initial.bottom).value, 0.5f)
        assertEquals(60f, (initial.bottom - initial.top).value, 0.5f)
        compose.onNodeWithContentDescription("关闭").assertDoesNotExist()
        assertTrue(initial.bottom - initial.top < (viewport.bottom - viewport.top) / 2)
        compose.runOnIdle { contentHeight.value = 100.dp }
        val updated = compose.onNode(isDialog()).getUnclippedBoundsInRoot()
        assertEquals(40f, ((updated.bottom - updated.top) - (initial.bottom - initial.top)).value, 0.5f)
        assertEquals(initial.bottom.value, updated.bottom.value, 0.5f)
    }

    @Test
    fun scrim_and_back_are_consumed_until_the_exit_animation_starts() {
        var dismissed = 0
        var underlyingTaps = 0
        var underlyingBacks = 0
        lateinit var back: OnBackPressedDispatcher
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    BackHandler { underlyingBacks++ }
                    Box(Modifier.size(280.dp, 480.dp).testTag("viewport")) {
                        Box(Modifier.fillMaxSize().clickable { underlyingTaps++ })
                        TestModalBottomDialog(onDismissed = { dismissed++ }) { dismiss ->
                            Text("测试关闭", modifier = Modifier.height(60.dp).clickable(onClick = dismiss))
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("viewport").performTouchInput { click(Offset(1f, 1f)) }
        compose.runOnIdle {
            back.onBackPressed()
            assertEquals(0, dismissed)
            assertEquals(0, underlyingTaps)
            assertEquals(0, underlyingBacks)
        }
        compose.onNodeWithContentDescription("关闭").assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("测试关闭").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("viewport").performTouchInput { click(Offset(1f, 1f)) }
        compose.runOnIdle {
            back.onBackPressed()
            assertEquals(1, underlyingTaps)
            assertEquals(1, underlyingBacks)
            assertEquals(0, dismissed)
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test
    fun entering_panel_is_clipped_by_the_stationary_bottom_corners() {
        compose.mainClock.autoAdvance = false
        var marginPx = 0
        var panelColor = Color.Unspecified
        compose.setContent {
            marginPx = with(LocalDensity.current) { 8.dp.roundToPx() }
            CompositionLocalProvider(LocalDeviceCorners provides DeviceCornerState()) {
                MaterialTheme {
                    panelColor = MaterialTheme.colors.elevatedCardBackground
                    Box(Modifier.size(280.dp, 480.dp).background(Color.Magenta).testTag("viewport")) {
                        TestModalBottomDialog(onDismissed = {}) { Spacer(Modifier.height(120.dp)) }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(96)
        val pixels = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        val bottom = pixels.height - marginPx - 2
        val leftCorner = pixels[marginPx + 1, bottom]
        val rightCorner = pixels[pixels.width - marginPx - 2, bottom]
        val outside = pixels[0, bottom]
        val center = pixels[pixels.width / 2, bottom]
        assertEquals(outside, leftCorner)
        assertEquals(outside, rightCorner)
        assertEquals(panelColor.red, center.red, 0.02f)
        assertEquals(panelColor.green, center.green, 0.02f)
        assertEquals(panelColor.blue, center.blue, 0.02f)
        assertTrue(center != outside)
    }
}

@Composable
private fun BoxScope.TestModalBottomDialog(
    onDismissed: () -> Unit,
    overlay: @Composable BoxScope.(dismiss: () -> Unit) -> Unit = {},
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    ModalBottomDialogHost {
        ModalBottomDialog(onDismissed = onDismissed, overlay = overlay, content = content)
    }
}
