package com.nevoit.material.navigation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nevoit.material.navigation.shape.DeviceCornerState
import com.nevoit.material.navigation.shape.LocalDeviceCorners
import com.kyant.shapes.RoundedRectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationHostTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun deepStackDisposesCoveredUiAndRestoresStateWithoutClearingItsViewModel() {
        val pages = Pages()
        show(pages)
        for (page in 0 until 8) {
            compose.runOnIdle {
                pages.setValue.getValue(page)(page + 100)
                pages.scopes.getValue(page).navigate(page + 1)
            }
            compose.waitForIdle()
        }
        val coveredModel = pages.models.getValue(7)
        val outgoingModel = pages.models.getValue(8)
        compose.runOnIdle {
            assertEquals(setOf(8), pages.composed)
            for (page in 0 until 8) {
                assertEquals(Lifecycle.State.CREATED, pages.lifecycles.getValue(page).currentState)
                assertFalse(pages.models.getValue(page).cleared)
            }
            assertEquals(Lifecycle.State.RESUMED, pages.lifecycles.getValue(8).currentState)
            pages.scopes.getValue(8).back()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(setOf(7), pages.composed)
            assertEquals(107, pages.values.getValue(7))
            assertSame(coveredModel, pages.models.getValue(7))
            assertFalse(coveredModel.cleared)
            assertTrue(outgoingModel.cleared)
            assertEquals(Lifecycle.State.DESTROYED, pages.lifecycles.getValue(8).currentState)
        }
    }

    @Test
    fun forwardAndBackWaitForTheIncomingPagesFirstPlacement() {
        val pages = Pages()
        show(pages)
        val forward = mutableListOf<Float>()
        val backward = mutableListOf<Float>()
        compose.runOnIdle {
            pages.onFirstPlacement = { page ->
                if (page == 1) forward += pages.transitions.getValue(1).progress.value
            }
            pages.scopes.getValue(0).navigate(1)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(setOf(1), pages.composed)
            assertEquals(listOf(0f), forward)
            pages.onFirstPlacement = { page ->
                if (page == 0) backward += pages.transitions.getValue(1).progress.value
            }
            pages.scopes.getValue(1).back()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf(1f), backward)
            assertEquals(2, pages.compositions.getValue(0))
            assertEquals(setOf(0), pages.composed)
        }
    }

    @Test
    fun closeToRootDoesNotRecomposeHiddenIntermediatePages() {
        val pages = Pages()
        show(pages)
        for (page in 0 until 6) {
            compose.runOnIdle { pages.scopes.getValue(page).navigate(page + 1) }
            compose.waitForIdle()
        }
        val compositions = pages.compositions.toMap()
        compose.runOnIdle { pages.handle.closeToRoot() }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(setOf(0), pages.composed)
            assertEquals(listOf(0), pages.navigator.backStack.map { it.destination })
            assertEquals(compositions.getValue(0) + 1, pages.compositions.getValue(0))
            for (page in 1..6) {
                assertEquals(compositions.getValue(page), pages.compositions.getValue(page))
                assertTrue(pages.models.getValue(page).cleared)
            }
            assertFalse(pages.models.getValue(0).cleared)
        }
    }

    @Test
    fun reopeningDuringExitKeepsTheEntryViewModelAndAnimationPosition() {
        val pages = Pages()
        show(pages)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1) }
        compose.waitForIdle()
        val entry = pages.navigator.current
        val model = pages.models.getValue(1)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(1).back() }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(96)
        compose.waitForIdle()
        compose.runOnIdle {
            val progress = pages.transitions.getValue(1).progress.value
            assertTrue(progress > 0f && progress < 1f)
            pages.scopes.getValue(0).navigate(1)
            assertEquals(entry, pages.navigator.current)
            assertEquals(progress, pages.transitions.getValue(1).progress.value, 0f)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(setOf(1), pages.composed)
            assertSame(model, pages.models.getValue(1))
            assertFalse(model.cleared)
            assertEquals(1f, pages.transitions.getValue(1).progress.value, 0f)
        }
    }

    @Test
    fun backFromReturnDestinationImmediatelyReleasesItsPendingExit() {
        val pages = Pages()
        show(pages)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1) }
        compose.waitForIdle()
        compose.runOnIdle { pages.scopes.getValue(1).navigate(2) }
        compose.waitForIdle()
        val outgoing = pages.models.getValue(2)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(2).back() }
        advanceFrames(4)
        compose.runOnIdle {
            assertTrue(2 in pages.composed)
            assertFalse(outgoing.cleared)
            pages.scopes.getValue(1).back()
            assertTrue("The older exit must end with its return destination", outgoing.cleared)
            assertEquals(0, pages.navigator.current.destination)
        }
        advanceFrames(1)
        compose.runOnIdle { assertFalse(2 in pages.composed) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(setOf(0), pages.composed) }
    }

    @Test
    fun alternatingPagesKeepMovingWhenTheExitingSiblingIsDisposed() {
        val pages = Pages()
        show(pages)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false

        var outgoing = 1
        for (incoming in listOf(2, 1, 2)) {
            compose.runOnIdle { pages.scopes.getValue(outgoing).back() }
            advanceFrames(6)
            compose.runOnIdle { pages.scopes.getValue(0).navigate(incoming) }
            advanceFrames(4)

            var previous = pages.transitions.getValue(incoming).progress.value
            var lastStep = 0f
            var removed = false
            for (frame in 0 until 24) {
                advanceFrames(1)
                val progress = pages.transitions.getValue(incoming).progress.value
                lastStep = progress - previous
                previous = progress
                if (outgoing !in pages.composed) {
                    removed = true
                    break
                }
            }
            assertTrue("The outgoing page never left composition", removed)
            assertTrue("The incoming page should still be moving", previous in 0.1f..0.9f)
            assertTrue(lastStep > 0f)

            // The linear tween must keep the same frame step across sibling removal. Restarting
            // it from the current position introduces a stationary frame and a slower remainder.
            repeat(3) {
                advanceFrames(1)
                val progress = pages.transitions.getValue(incoming).progress.value
                assertEquals(lastStep, progress - previous, 0.005f)
                previous = progress
            }
            advanceFrames(24)
            compose.runOnIdle {
                assertEquals(setOf(incoming), pages.composed)
                assertEquals(1f, pages.transitions.getValue(incoming).progress.value, 0f)
            }
            outgoing = incoming
        }
    }

    @Test
    fun incomingCallerScrimCoversAnExitingSibling() {
        val pages = CallerPages()
        showCallers(pages)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(1).back() }
        advanceFrames(6)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(2, pages.callers.getValue(2)) }
        advanceFrames(3)
        compose.waitUntil { pages.navigator.current.destination == 2 }
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val exiting = pixels[pixels.width / 3, pixels.height / 3]
        assertTrue("The incoming page must dim the exiting red page", exiting.red in 0.1f..0.9f)
        assertEquals(0f, exiting.green, 0.02f)
        assertEquals(0f, exiting.blue, 0.02f)
    }

    @Test
    fun returnStaysAboveItsOwnScrimAndBelowTheIncomingPagesScrim() {
        val pages = CallerPages()
        showCallers(pages)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(1).back() }
        advanceFrames(4)
        val before = compose.onRoot().captureToImage().toPixelMap()
        assertTrue(before[before.width / 3, before.height / 3].red > 0.98f)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(2, pages.callers.getValue(2)) }
        advanceFrames(4)
        compose.waitUntil { pages.navigator.current.destination == 2 }
        val after = compose.onRoot().captureToImage().toPixelMap()
        val returning = after[after.width / 3, after.height / 3]
        assertTrue(returning.red in 0.1f..0.9f)
        assertEquals(0f, returning.green, 0.02f)
        assertEquals(0f, returning.blue, 0.02f)
    }

    @Test
    fun returnDrawsAboveLazyRowClippingAndSiblingsAndCanReopenTheRetainedEntry() {
        val pages = CallerPages()
        showCallers(pages, coverRoot = true)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        val entry = pages.navigator.current
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(1).back() }
        advanceFrames(30)
        compose.runOnIdle {
            assertTrue(pages.transitions.getValue(1).progress.value > 0f)
        }
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val callerCenter = with(compose.density) { 64.dp.roundToPx() }
        assertTrue("The return must stay above its own scrim", pixels[callerCenter, callerCenter].red > 0.98f)
        assertEquals(0f, pixels[callerCenter, callerCenter].green, 0.02f)
        val belowRow = with(compose.density) { 108.dp.roundToPx() }
        assertTrue(pixels[callerCenter, belowRow].red > 0f)
        compose.runOnIdle {
            val progress = pages.transitions.getValue(1).progress.value
            pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1))
            assertEquals(entry, pages.navigator.current)
            assertEquals(progress, pages.transitions.getValue(1).progress.value, 0f)
        }
        advanceFrames(50)
        compose.runOnIdle { assertEquals(1f, pages.transitions.getValue(1).progress.value, 0f) }
    }

    @Test
    fun missingCallerUsesSideExitAfterTheUnderlayIsComposed() {
        val pages = CallerPages()
        showCallers(pages)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            pages.showFirstCaller = false
            pages.scopes.getValue(1).back()
        }
        advanceFrames(8)
        compose.runOnIdle {
            assertEquals(setOf(0, 1), pages.composed)
            assertEquals("A side exit keeps the reveal frozen", 1f, pages.transitions.getValue(1).progress.value, 0f)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(setOf(0), pages.composed) }
    }

    @Test
    fun attachedButOffscreenCallerAlsoUsesSideExit() {
        val pages = CallerPages()
        showCallers(pages)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            pages.callerTranslationY = -10000f
            pages.scopes.getValue(1).back()
        }
        advanceFrames(8)
        compose.runOnIdle {
            assertTrue(pages.callers.getValue(1).visibility.coordinates?.isAttached == true)
            assertEquals(1f, pages.transitions.getValue(1).progress.value, 0f)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun callerLeavingTheViewportEndsAnAlreadyFollowingReturn() {
        val pages = CallerPages()
        showCallers(pages, followDistance = 1000f)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(1).back() }
        advanceFrames(4)
        compose.runOnIdle {
            assertTrue(pages.callers.getValue(1).visibility.owner?.followsCaller == true)
            pages.callerTranslationY = -10000f
        }
        advanceFrames(4)
        compose.runOnIdle {
            assertEquals(setOf(0), pages.composed)
            assertEquals(null, pages.callers.getValue(1).visibility.owner)
        }
    }

    @Test
    fun retainedButUnplacedCallerEndsTheReturn() {
        val pages = CallerPages()
        showCallers(pages, followDistance = 1000f)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(1).back() }
        advanceFrames(4)
        val coordinates = pages.callers.getValue(1).visibility.coordinates
        compose.runOnIdle { pages.placeFirstCaller = false }
        advanceFrames(4)
        compose.runOnIdle {
            assertTrue("The lazy-style retained node is still attached", coordinates?.isAttached == true)
            assertEquals(null, pages.callers.getValue(1).visibility.coordinates)
            assertEquals(setOf(0), pages.composed)
        }
    }

    @Test
    fun followingKeepsTheUnderlayCachedAndScrimAboveShadeAndFloatingControls() {
        val pages = CallerPages()
        showCallers(pages, followDistance = 1000f, rootOverlays = true)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pages.scopes.getValue(1).back() }
        advanceFrames(4)
        compose.runOnIdle { assertTrue(pages.callers.getValue(1).visibility.owner?.followsCaller == true) }
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val shadeY = with(compose.density) { 40.dp.roundToPx() }
        val floatingInset = with(compose.density) { 24.dp.roundToPx() }
        val shade = pixels[pixels.width - 10, shadeY]
        val floating = pixels[pixels.width - floatingInset, pixels.height - floatingInset]
        assertTrue("The scrim must cover the page's shade", shade.blue in 0.1f..0.9f)
        assertTrue("The scrim must cover floating controls", floating.red in 0.1f..0.9f)
        assertEquals(floating.red, floating.green, 0.02f)
        assertTrue("The return must remain above the scrim", pixels[pixels.width / 3, pixels.height / 3].red > 0.98f)

        val rootDraws = pages.draws.getValue(0)
        advanceFrames(4)
        compose.runOnIdle {
            assertEquals("Following must not re-record the underlay", rootDraws, pages.draws.getValue(0))
        }
    }

    @Test
    fun settledCallerPageDoesNotKeepAnUnderlayScrim() {
        val pages = CallerPages()
        showCallers(pages, hideSettledPages = true)
        compose.runOnIdle { pages.scopes.getValue(0).navigate(1, pages.callers.getValue(1)) }
        compose.waitForIdle()

        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val background = pixels[pixels.width / 2, pixels.height / 2]
        assertEquals(1f, background.red, 0.02f)
        assertEquals(1f, background.green, 0.02f)
        assertEquals(1f, background.blue, 0.02f)
    }

    private fun showCallers(
        pages: CallerPages,
        coverRoot: Boolean = false,
        hideSettledPages: Boolean = false,
        followDistance: Float = 0.25f,
        rootOverlays: Boolean = false,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalDeviceCorners provides remember { DeviceCornerState() }) {
                NavigationHost(
                    modifier = if (hideSettledPages) Modifier.background(Color.White) else Modifier,
                    navigator = pages.navigator,
                    pageViewModelStores = pages.stores,
                    animationSpec = tween(640, easing = LinearEasing),
                    callerFollowDistance = followDistance,
                ) {
                    val scope = this
                    val page = destination
                    val transition = checkNotNull(LocalPageTransitionState.current)
                    DisposableEffect(entry.id) {
                        pages.composed += page
                        onDispose { pages.composed -= page }
                    }
                    SideEffect {
                        pages.scopes[page] = scope
                        pages.transitions[page] = transition
                    }
                    Box(Modifier.fillMaxSize().drawWithContent {
                        pages.draws[page] = pages.draws.getOrDefault(page, 0) + 1
                        if (!hideSettledPages || page == 0 || transition.isTransitioning.value) drawContent()
                    }.background(when (page) {
                        1 -> Color.Red
                        2 -> Color.Blue
                        else -> Color.Green
                    })) {
                        if (page == 0) {
                            if (coverRoot) {
                                LazyRow(Modifier.padding(24.dp).fillMaxWidth().height(80.dp)) {
                                    items(2) { index ->
                                        val destination = index + 1
                                        val color = if (destination == 1) Color.Red else Color.Blue
                                        val caller = rememberNavigationCaller(RoundedRectangle(12.dp), color, destination)
                                        SideEffect { pages.callers[destination] = caller }
                                        Box(Modifier.size(80.dp).navigationCaller(caller).background(color))
                                    }
                                }
                            } else for (destination in 1..2) {
                                if (destination == 1 && !pages.showFirstCaller) continue
                                val color = if (destination == 1) Color.Red else Color.Blue
                                val caller = rememberNavigationCaller(RoundedRectangle(12.dp), color, destination)
                                SideEffect { pages.callers[destination] = caller }
                                Box(
                                    Modifier.align(if (destination == 1) Alignment.TopStart else Alignment.BottomEnd)
                                        .padding(24.dp)
                                ) {
                                    Layout(content = {
                                        Box(Modifier.size(80.dp).graphicsLayer {
                                            translationY = if (destination == 1) pages.callerTranslationY else 0f
                                        }.navigationCaller(caller).background(color))
                                    }) { measurables, constraints ->
                                        val child = measurables.single().measure(constraints)
                                        layout(child.width, child.height) {
                                            if (destination != 1 || pages.placeFirstCaller) child.place(0, 0)
                                        }
                                    }
                                }
                            }
                            if (coverRoot) Box(Modifier.fillMaxSize().background(Color.Green))
                            if (rootOverlays) {
                                Box(Modifier.fillMaxWidth().height(56.dp).background(Color.Blue))
                                Box(Modifier.align(Alignment.BottomEnd).size(48.dp).background(Color.Yellow))
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private class CallerPages {
        val navigator = Navigator(0)
        val stores = PageViewModelStores()
        val scopes = mutableMapOf<Int, NavigationScope<Int>>()
        val callers = mutableMapOf<Int, NavigationCaller>()
        val transitions = mutableMapOf<Int, PageTransitionState>()
        val draws = mutableMapOf<Int, Int>()
        val composed = mutableSetOf<Int>()
        var showFirstCaller by mutableStateOf(true)
        var placeFirstCaller by mutableStateOf(true)
        var callerTranslationY by mutableFloatStateOf(0f)
    }

    private fun advanceFrames(count: Int) {
        repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }

    @Test
    fun restoredBackStackInitiallyComposesOnlyItsTopEntry() {
        val navigator = Navigator(
            initialBackStack = (0..5).map { PageEntry(it.toLong() + 40, it) },
            nextEntryId = 46,
        )
        val pages = Pages(navigator)
        show(pages)
        compose.runOnIdle {
            assertEquals(setOf(5), pages.composed)
            assertEquals(setOf(5), pages.compositions.keys)
            pages.scopes.getValue(5).back()
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(setOf(4), pages.composed)
            assertEquals(1f, pages.transitions.getValue(4).progress.value, 0f)
        }
    }

    private fun show(pages: Pages) {
        compose.setContent {
            CompositionLocalProvider(LocalDeviceCorners provides remember { DeviceCornerState() }) {
                NavigationHost(
                    navigator = pages.navigator,
                    pageViewModelStores = pages.stores,
                    animationSpec = tween(320, easing = LinearEasing),
                    onHostReady = { pages.handle = it },
                ) {
                    val scope = this
                    val page = destination
                    val lifecycle = LocalLifecycleOwner.current.lifecycle
                    val transition = checkNotNull(LocalPageTransitionState.current)
                    val model = viewModel { PageModel() }
                    var value by rememberSaveable { mutableIntStateOf(0) }
                    val placed = remember { booleanArrayOf(false) }
                    DisposableEffect(entry.id) {
                        pages.composed += page
                        pages.compositions[page] = pages.compositions.getOrDefault(page, 0) + 1
                        onDispose { pages.composed -= page }
                    }
                    SideEffect {
                        pages.scopes[page] = scope
                        pages.lifecycles[page] = lifecycle
                        pages.transitions[page] = transition
                        pages.models[page] = model
                        pages.values[page] = value
                        pages.setValue[page] = { value = it }
                    }
                    Box(
                        Modifier.fillMaxSize().layout { measurable, constraints ->
                            val child = measurable.measure(constraints)
                            layout(child.width, child.height) {
                                child.place(0, 0)
                                if (!placed[0]) {
                                    placed[0] = true
                                    pages.onFirstPlacement(page)
                                }
                            }
                        }
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private class Pages(val navigator: Navigator<Int> = Navigator(0)) {
        val stores = PageViewModelStores()
        val composed = mutableSetOf<Int>()
        val compositions = mutableMapOf<Int, Int>()
        val scopes = mutableMapOf<Int, NavigationScope<Int>>()
        val lifecycles = mutableMapOf<Int, Lifecycle>()
        val transitions = mutableMapOf<Int, PageTransitionState>()
        val models = mutableMapOf<Int, PageModel>()
        val values = mutableMapOf<Int, Int>()
        val setValue = mutableMapOf<Int, (Int) -> Unit>()
        var onFirstPlacement: (Int) -> Unit = {}
        lateinit var handle: NavigationHostHandle
    }

    private class PageModel : ViewModel() {
        var cleared = false
            private set

        override fun onCleared() {
            cleared = true
        }
    }
}
