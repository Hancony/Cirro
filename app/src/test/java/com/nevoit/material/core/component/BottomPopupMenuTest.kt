package com.nevoit.material.core.component

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomPopupMenuTest {
    @Test
    fun backPopsOnePageAndKeepsTheParentUntilTheExitFinishes() {
        val navigation = BottomPopupMenuNavigation()
        var parentBacks = 0
        var childBacks = 0
        var dismissals = 0
        val parent = BottomPopupMenuPage(null, { parentBacks++ }) {}
        val child = BottomPopupMenuPage(parent, { childBacks++ }) {}
        navigation.show(parent)
        navigation.show(child)

        navigation.back { dismissals++ }
        assertTrue(child.exiting)
        assertFalse(parent.exiting)
        assertTrue(navigation.isActive(parent))
        assertFalse(navigation.isActive(child))
        assertEquals(listOf(child), navigation.childrenOf(parent))
        assertEquals(1, childBacks)
        assertEquals(0, parentBacks)
        assertEquals(0, dismissals)

        navigation.finishDismiss(child)
        assertTrue(navigation.isActive(parent))
        navigation.back { dismissals++ }
        navigation.finishDismiss(parent)
        assertEquals(1, parentBacks)
        assertTrue(navigation.isActive(null))
        navigation.back { dismissals++ }
        assertEquals(1, dismissals)
    }

    @Test
    fun anotherSubmenuCanOpenBeforeThePreviousExitFinishes() {
        val navigation = BottomPopupMenuNavigation()
        val first = BottomPopupMenuPage(null, {}) {}
        val second = BottomPopupMenuPage(null, {}) {}
        navigation.show(first)
        navigation.hide(first)
        assertTrue(navigation.isActive(null))
        navigation.show(second)
        assertTrue(navigation.isActive(second))
        assertEquals(1, second.depth)
        navigation.finishDismiss(first)
        assertEquals(listOf(second), navigation.pages)
        assertTrue(navigation.isActive(second))
    }

    @Test
    fun returningAgainDuringAnExitPopsTheNextLevel() {
        val navigation = BottomPopupMenuNavigation()
        val parent = BottomPopupMenuPage(null, {}) {}
        val child = BottomPopupMenuPage(parent, {}) {}
        navigation.show(parent)
        navigation.show(child)
        navigation.back {}
        navigation.back {}
        assertTrue(parent.exiting)
        assertTrue(child.exiting)
        assertTrue(navigation.isActive(null))
        assertEquals(listOf(parent, child), navigation.pages)
    }

    @Test
    fun oldExitDoesNotRemoveAReopenedSiblingOrItsDescendants() {
        val navigation = BottomPopupMenuNavigation()
        val first = BottomPopupMenuPage(null, {}) {}
        val second = BottomPopupMenuPage(null, {}) {}
        val child = BottomPopupMenuPage(second, {}) {}
        navigation.show(first)
        navigation.hide(first)
        navigation.show(second)
        navigation.show(child)
        navigation.hide(first)
        assertFalse(second.exiting)
        assertFalse(child.exiting)
        navigation.finishDismiss(first)
        assertEquals(listOf(second, child), navigation.pages)
        assertTrue(navigation.isActive(child))
    }

    @Test
    fun submenuExitEndsEightDpOutsideTheScreenRegardlessOfCallerPadding() {
        for (density in listOf(1f, 3f)) for (paddingDp in listOf(0f, 8f, 24f)) {
            val screenHeight = 800f * density
            val menuHeight = (240 * density).toInt()
            val padding = paddingDp * density
            val restingTop = screenHeight - padding - menuHeight
            val exitOffset = bottomPopupMenuSubmenuTranslation(menuHeight, padding, 8f * density, 0f)
            assertEquals(screenHeight + 8f * density, restingTop + exitOffset, 0.001f)
            assertEquals(0f, bottomPopupMenuSubmenuTranslation(menuHeight, padding, 8f * density, 1f), 0f)
        }
    }

    @Test
    fun reopeningTheSameSubmenuReversesItsRetainedExit() {
        val navigation = BottomPopupMenuNavigation()
        val page = BottomPopupMenuPage(null, {}) {}
        navigation.show(page)
        navigation.hide(page)
        navigation.show(page)
        navigation.finishDismiss(page)
        assertFalse(page.exiting)
        assertTrue(navigation.isActive(page))
        assertEquals(listOf(page), navigation.pages)
    }

    @Test
    fun hidingAParentAlsoClosesItsDescendantsWithoutTouchingEarlierPages() {
        val navigation = BottomPopupMenuNavigation()
        var childBacks = 0
        val parent = BottomPopupMenuPage(null, {}) {}
        val child = BottomPopupMenuPage(parent, { childBacks++ }) {}
        navigation.show(parent)
        navigation.show(child)
        navigation.hide(parent)
        assertTrue(parent.exiting)
        assertTrue(child.exiting)
        assertEquals(1, childBacks)
        navigation.remove(parent)
        assertTrue(navigation.pages.isEmpty())
    }

    @Test
    fun aCoveredPageCannotOpenAnUnrelatedBranch() {
        val navigation = BottomPopupMenuNavigation()
        val first = BottomPopupMenuPage(null, {}) {}
        val sibling = BottomPopupMenuPage(null, {}) {}
        navigation.show(first)
        navigation.show(sibling)
        assertEquals(listOf(first), navigation.pages)
        navigation.remove(sibling)
        assertSame(first, navigation.pages.single())
    }

    @Test
    fun attachmentBounceCanOvershootWithoutChangingTheMenuRevealLimit() {
        val caller = Size(28f, 28f)
        val panel = Size(200f, 200f)
        assertEquals(1f, bottomPopupMenuContentScale(caller, panel, 1.1f), 0.0001f)
        assertTrue(bottomPopupMenuContentScale(caller, panel, 1.1f, allowOvershoot = true) > 1f)
        assertEquals(0.14f, bottomPopupMenuContentScale(caller, panel, -0.1f, allowOvershoot = true), 0.0001f)
    }

    @Test
    fun attachmentsKeepTheCollapsedMenuCenteredOnItsCallerOnEverySide() {
        val menu = IntSize(200, 180)
        val attached = IntSize(80, 40)
        val viewport = IntSize(800, 600)
        val viewportOffset = Offset(17f, 31f)
        val origin = Offset(350f, 140f)
        for (side in BottomPopupMenuSide.entries) for (direction in LayoutDirection.entries) {
            val geometry = bottomPopupMenuAttachmentLayout(menu, attached, side, 8, direction)
            val groupTopLeft = Offset(
                (viewport.width - geometry.size.width) / 2f,
                (viewport.height - geometry.size.height).toFloat(),
            )
            val center = viewportOffset + groupTopLeft + Offset(
                geometry.menuOffset.x + menu.width / 2f,
                geometry.menuOffset.y + menu.height / 2f,
            )
            val translation = bottomPopupMenuTranslation(
                origin, viewportOffset + geometry.menuViewportShift, viewport, menu, 0f,
            )
            assertEquals("$side $direction", origin, center + translation)
        }
    }

    @Test
    fun topAttachmentKeepsTheMenuBottomFixedAndSitsOutsideItsBounds() {
        val geometry = bottomPopupMenuAttachmentLayout(
            IntSize(200, 200), IntSize(200, 56), BottomPopupMenuSide.Top, 8, LayoutDirection.Ltr,
        )
        assertEquals(IntSize(200, 264), geometry.size)
        assertEquals(IntOffset(0, 64), geometry.menuOffset)
        assertEquals(IntOffset.Zero, geometry.attachmentOffset)
        assertEquals(Offset.Zero, geometry.menuViewportShift)
    }

    @Test
    fun noAttachmentPreservesTheExistingMenuGeometry() {
        val geometry = bottomPopupMenuAttachmentLayout(
            IntSize(200, 180), IntSize.Zero, BottomPopupMenuSide.Start, 8, LayoutDirection.Rtl,
        )
        assertEquals(IntSize(200, 180), geometry.size)
        assertEquals(IntOffset.Zero, geometry.menuOffset)
        assertEquals(Offset.Zero, geometry.menuViewportShift)
    }

    @Test
    fun dismissalKeepsContentUntilExitFinishes() {
        val state = BottomPopupMenuHostState()
        val request = request()
        state.show(request)
        state.dismiss(request.owner)
        assertFalse(state.expanded)
        assertSame(request, state.request)
        state.finishDismiss(request)
        assertNull(state.request)
    }

    @Test
    fun disposingAnOldCallerCannotDismissTheNewCallersMenu() {
        val state = BottomPopupMenuHostState()
        val old = request()
        val current = request()
        state.show(old)
        state.show(current)
        state.dismiss(old.owner)
        assertTrue(state.expanded)
        assertSame(current, state.request)
    }

    @Test
    fun oldExitCompletionCannotRemoveAReplacementThatIsAlsoClosing() {
        val state = BottomPopupMenuHostState()
        val old = request()
        val current = request()
        state.show(old)
        state.dismiss(old.owner)
        state.show(current)
        state.dismiss(current.owner)
        state.finishDismiss(old)
        assertSame(current, state.request)
        state.finishDismiss(current)
        assertNull(state.request)
    }

    @Test
    fun reopeningSurvivesAnInterruptedExitCompletion() {
        val state = BottomPopupMenuHostState()
        val request = request()
        state.show(request)
        state.dismiss(request.owner)
        state.show(request)
        state.finishDismiss(request)
        assertTrue(state.expanded)
        assertSame(request, state.request)
    }

    @Test
    fun collapsedMenuLandsAtCallerCenterAcrossWindowOffsets() {
        val translation = bottomPopupMenuTranslation(
            originInWindow = Offset(350f, 140f),
            viewportPositionInWindow = Offset(32f, 52f),
            viewportSize = IntSize(376, 776),
            menuSize = IntSize(376, 200),
            progress = 0f,
        )
        val finalCenterInWindow = Offset(220f, 728f)
        assertEquals(Offset(350f, 140f), finalCenterInWindow + translation)
    }

    @Test
    fun collapsedMenuLandsAtCallerCenterWithoutReservingTheNavigationBar() {
        // An 800px-high host at (20, 40) reserves max(24px status bar, 12px padding)
        // at the top and only 12px padding at the bottom, even with a 30px navigation bar.
        val translation = bottomPopupMenuTranslation(
            originInWindow = Offset(350f, 140f),
            viewportPositionInWindow = Offset(32f, 64f),
            viewportSize = IntSize(376, 764),
            menuSize = IntSize(376, 200),
            progress = 0f,
        )
        val finalCenterInWindow = Offset(220f, 728f)
        assertEquals(Offset(350f, 140f), finalCenterInWindow + translation)
    }

    @Test
    fun fullyExpandedMenuHasNoTranslationEvenWhenCallerIsOutsideMenuBounds() {
        val translation = bottomPopupMenuTranslation(
            Offset(900f, 20f), Offset(30f, 50f), IntSize(1000, 600), IntSize(976, 250), 1f,
        )
        assertEquals(0f, translation.x, 0f)
        assertEquals(0f, translation.y, 0f)
    }

    @Test
    fun wideCallerUsesItsShorterSideForHandoff() {
        assertTrue(bottomPopupMenuWithinHandoffDistance(Offset(0f, 40f), Size(300f, 40f), 1f))
        assertFalse(bottomPopupMenuWithinHandoffDistance(Offset(0f, 41f), Size(300f, 40f), 1f))
        assertFalse(bottomPopupMenuWithinHandoffDistance(Offset(41f, 0f), Size(40f, 300f), 1f))
    }

    @Test
    fun handoffUsesCenterDistanceIncludingDiagonalMotionAndSpringUndershoot() {
        val size = Size(20f, 40f)
        assertTrue(bottomPopupMenuWithinHandoffDistance(Offset(24f, 32f), size, 2f))
        assertFalse(bottomPopupMenuWithinHandoffDistance(Offset(25f, 32f), size, 2f))
        assertTrue(bottomPopupMenuWithinHandoffDistance(Offset(-24f, -32f), size, 2f))
    }

    private fun request() =
        BottomPopupMenuRequest(Any(), Offset.Zero, 12.dp, mutableStateOf(RectangleShape)) {}
}
