package com.nevoit.cirro.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MvFullscreenStateTest {
    @Test
    fun exitRemovesTheOverlayImmediatelyButRetainsTheSavedPadding() {
        val state = MvFullscreenState()
        val insets = MvNavigationInsets(1, 0, 0, 0, 24)
        state.observeNavigationInsets(insets)
        state.open(42L)
        state.close()

        assertNull(state.mediaId)
        assertSame(insets, state.navigationRestore)

        state.finishNavigationRestore(insets)
        assertNull(state.navigationRestore)
    }

    @Test
    fun metadataUpdatesKeepFullscreenButSwitchingVideosExitsImmediately() {
        val state = MvFullscreenState()
        state.open(42L)
        state.updateVideo(42L)
        assertEquals(42L, state.mediaId)

        state.updateVideo(43L)
        assertNull(state.mediaId)
    }

    @Test
    fun hiddenBarsCannotOverwriteTheInsetsCapturedBeforeEnteringFullscreen() {
        val state = MvFullscreenState()
        val previous = MvNavigationInsets(1, 0, 0, 0, 24)
        state.observeNavigationInsets(previous)
        state.open(42L)
        state.observeNavigationInsets(MvNavigationInsets(2, 0, 0, 0, 0))
        state.close()
        state.observeNavigationInsets(MvNavigationInsets(1, 0, 0, 0, 0))

        assertSame(previous, state.navigationRestore)
    }

    @Test
    fun restoredInsetsBecomeTheBaselineForTheNextSession() {
        val state = MvFullscreenState()
        val previous = MvNavigationInsets(1, 0, 0, 0, 24)
        val current = MvNavigationInsets(1, 0, 0, 0, 48)
        state.observeNavigationInsets(previous)
        state.open(42L)
        state.close()
        state.finishNavigationRestore(previous)
        state.observeNavigationInsets(current)
        state.open(42L)
        state.finishNavigationRestore(previous)

        assertSame(current, state.navigationRestore)
    }

    @Test
    fun confirmedSystemInsetsReplaceTheBaselineWhenTheyDifferFromTheSavedValue() {
        val state = MvFullscreenState()
        val previous = MvNavigationInsets(1, 0, 0, 0, 24)
        val actual = MvNavigationInsets(1, 0, 0, 0, 48)
        state.observeNavigationInsets(previous)
        state.open(42L)
        state.close()
        state.finishNavigationRestore(previous, actual)
        state.open(42L)

        assertSame(actual, state.navigationRestore)
    }

    @Test
    fun aLateRestorationCannotClearThePaddingOfAnAlreadyReopenedPlayer() {
        val state = MvFullscreenState()
        val previous = MvNavigationInsets(1, 0, 0, 0, 24)
        state.observeNavigationInsets(previous)
        state.open(42L)
        state.close()
        state.open(42L)
        state.finishNavigationRestore(previous)

        assertSame(previous, state.navigationRestore)
    }

    @Test
    fun visibleZeroInsetsDuringRotationDoNotReleaseTheSavedPadding() {
        val state = MvFullscreenState()
        val saved = MvNavigationInsets(1, 0, 0, 0, 56)
        state.observeNavigationInsets(saved)
        state.open(42L)
        state.close()

        repeat(3) {
            state.finishNavigationRestore(saved, MvNavigationInsets(1, 0, 0, 0, 0))
            assertSame(saved, state.navigationRestore)
        }

        state.finishNavigationRestore(saved, MvNavigationInsets(1, 0, 0, 0, 56))
        assertNull(state.navigationRestore)
    }

    @Test
    fun aWindowThatOriginallyHadNoNavigationPaddingCanStillFinishRestoring() {
        val state = MvFullscreenState()
        val saved = MvNavigationInsets(1, 0, 0, 0, 0)
        state.observeNavigationInsets(saved)
        state.open(42L)
        state.close()
        state.finishNavigationRestore(saved, saved)

        assertNull(state.navigationRestore)
    }
}
