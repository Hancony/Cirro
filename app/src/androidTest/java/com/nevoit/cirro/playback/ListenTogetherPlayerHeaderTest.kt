package com.nevoit.cirro.playback

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nevoit.cirro.data.ListenTogetherListeningTime
import com.nevoit.cirro.data.ListenTogetherRoomUser
import com.nevoit.material.theme.MaterialTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class ListenTogetherPlayerHeaderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun loaded_avatar_survives_missing_url_pending_transition_and_fade_out() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File.createTempFile("together-avatar-", ".png", context.cacheDir)
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val original = ListenTogetherPlayerPresentation(
            ListenTogetherRoomUser(7, "自己", "", null),
            ListenTogetherRoomUser(8, "好友", file.toURI().toString(), null), true, null,
        )
        val presentation = mutableStateOf<ListenTogetherPlayerPresentation?>(original)
        try {
            compose.setContent {
                MaterialTheme {
                    Box(Modifier.background(Color.Black)) {
                        ListenTogetherPlayerHeader(
                            presentation.value, ColorProducer { Color.White }, Modifier.testTag("avatar-image-header"),
                        )
                    }
                }
            }
            fun redPixel(): Float {
                val pixels = compose.onNodeWithTag("avatar-image-header").captureToImage().toPixelMap()
                // Sample away from the pending spinner, inside the peer's circular image.
                return pixels[(pixels.width * 2 / 3), (pixels.height * 2 / 5)].red
            }
            compose.waitUntil(5_000) { redPixel() > 0.3f }
            compose.runOnIdle {
                presentation.value = original.copy(peer = original.peer!!.copy(avatarUrl = ""), peerPending = false)
            }
            compose.waitForIdle()
            assertTrue(redPixel() > 0.9f)
            compose.mainClock.autoAdvance = false
            compose.runOnIdle { presentation.value = null }
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(100)
            compose.waitForIdle()
            assertTrue("The avatar image cleared before fade-out finished", redPixel() > 0.1f)
            compose.mainClock.advanceTimeBy(300)
            compose.waitForIdle()
            compose.onNodeWithTag("avatar-image-header").assertDoesNotExist()
        } finally { file.delete() }
    }

    @Test
    fun avatars_remain_until_fade_finishes_and_reappearing_cancels_removal() {
        val original = ListenTogetherPlayerPresentation(
            ListenTogetherRoomUser(7, "自己", "", null),
            ListenTogetherRoomUser(8, "好友", "", null), false, null,
        )
        val presentation = mutableStateOf<ListenTogetherPlayerPresentation?>(original)
        val visible = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                ListenTogetherPlayerHeader(
                    presentation.value, ColorProducer { Color.White },
                    Modifier.testTag("fading-header"), visible = visible.value,
                )
            }
        }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.runOnIdle { presentation.value = null }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.onNodeWithTag("fading-header").assertExists()
        compose.runOnIdle { presentation.value = original }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("好友的头像").assertIsDisplayed()
        compose.runOnIdle { visible.value = false }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("好友的头像").assertDoesNotExist()
        compose.runOnIdle { visible.value = true }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("好友的头像").assertIsDisplayed()
        compose.runOnIdle { presentation.value = null }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag("fading-header").assertDoesNotExist()
    }

    @Test
    fun background_pats_wait_until_resumed_and_do_not_replay_on_every_resume() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        val vibrations = AtomicInteger()
        val pats = Channel<Long>(Channel.CONFLATED)
        val haptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                vibrations.incrementAndGet()
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalHapticFeedback provides haptic) {
                MaterialTheme {
                    ListenTogetherPlayerHeader(
                        ListenTogetherPlayerPresentation(
                            ListenTogetherRoomUser(7, "自己", "", null),
                            ListenTogetherRoomUser(8, "好友", "", null), false, null,
                        ),
                        color = ColorProducer { Color.White }, pats = pats,
                    )
                }
            }
        }
        compose.runOnIdle { pats.trySend(7) }
        compose.runOnIdle { org.junit.Assert.assertEquals(0, vibrations.get()) }
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.waitUntil(5_000) { vibrations.get() == 1 }
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.runOnIdle { org.junit.Assert.assertEquals(1, vibrations.get()) }
        compose.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            pats.trySend(8)
            pats.trySend(7)
        }
        compose.runOnIdle { org.junit.Assert.assertEquals(1, vibrations.get()) }
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.waitUntil(5_000) { vibrations.get() == 2 }
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.DESTROYED }
    }

    @Test
    fun avatars_sit_above_cover_without_duration_and_double_taps_target_each_user() {
        val pending = mutableStateOf(true)
        val pats = mutableListOf<Boolean>()
        compose.setContent {
            MaterialTheme {
                Column {
                    ListenTogetherPlayerHeader(
                        ListenTogetherPlayerPresentation(
                            ListenTogetherRoomUser(7, "自己", "", null),
                            ListenTogetherRoomUser(8, "好友", "", null),
                            pending.value,
                            ListenTogetherListeningTime(65, 100, 0, false),
                        ),
                        color = ColorProducer { Color.White },
                        modifier = Modifier.testTag("together-header"),
                        onPat = { pats += it },
                    )
                    Box(Modifier.size(200.dp).testTag("cover"))
                }
            }
        }
        compose.onNodeWithContentDescription("自己的头像").assertIsDisplayed()
        compose.onNodeWithContentDescription("好友的头像").assertIsDisplayed()
        compose.onNodeWithText("01:05").assertDoesNotExist()
        compose.onNodeWithContentDescription("正在连接对方").assertIsDisplayed()
        val header = compose.onNodeWithTag("together-header").getUnclippedBoundsInRoot()
        val cover = compose.onNodeWithTag("cover").getUnclippedBoundsInRoot()
        assertTrue(header.bottom <= cover.top)
        compose.runOnIdle { pending.value = false }
        compose.onNodeWithContentDescription("正在连接对方").assertDoesNotExist()
        compose.onNodeWithText("01:05").assertDoesNotExist()
        compose.onNodeWithContentDescription("自己的头像").performTouchInput { doubleClick() }
        compose.onNodeWithContentDescription("好友的头像").performTouchInput { doubleClick() }
        compose.runOnIdle { org.junit.Assert.assertEquals(listOf(true, false), pats) }
    }
}
