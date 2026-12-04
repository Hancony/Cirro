package com.nevoit.cirro.playback

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.nevoit.cirro.playback.vinyl.VinylAppearance
import com.nevoit.cirro.playback.vinyl.PlayerVinylArtworkState
import com.nevoit.cirro.playback.vinyl.rememberExpandedPlayerVinylPainter
import com.nevoit.cirro.playback.vinyl.rememberRetainedVinylPainter
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertSame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test

class PlayerExpandedVinylArtworkTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun openingUsesTheSmallLabelOnTheExpandedRecordUntilTheLargeLabelIsReady() {
        val mini = ColorPainter(Color.Red)
        val state = PlayerVinylArtworkState().apply {
            publish(request("cover"), "cover", mini)
            appearance = VinylAppearance("cover", null, null)
        }
        val expanded = mutableStateOf<PlayerArtwork?>(null)
        val small = PlayerArtwork("cover", Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.RED)
        })
        lateinit var shown: Painter
        compose.setContent {
            val painter = rememberExpandedPlayerVinylPainter(
                state, "cover", expanded.value, 300, waitExpired = false, thumbnail = small,
            )
            SideEffect { shown = painter }
            Image(painter, contentDescription = null, Modifier.size(100.dp).testTag("record"))
        }
        compose.runOnIdle { assertNotSame(mini, shown) }
        val pixels = compose.onNodeWithTag("record").captureToImage().toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        assertEquals(1f, center.red, 0.01f)
        assertEquals(0f, center.blue, 0.01f)
        compose.runOnIdle {
            val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.BLUE)
            }
            expanded.value = PlayerArtwork("cover", bitmap)
        }
        val loaded = compose.onNodeWithTag("record").captureToImage().toPixelMap()
        assertEquals(1f, loaded[loaded.width / 2, loaded.height / 2].blue, 0.01f)
        assertEquals(0f, loaded[loaded.width / 2, loaded.height / 2].red, 0.01f)
    }

    @Test
    fun aNewMiniThumbnailCannotDowngradeTheExpandedRecordWhileItsLargeImageLoads() {
        val first = VinylAppearance("first", null, null)
        val next = VinylAppearance("next", null, null)
        val appearance = mutableStateOf<VinylAppearance?>(first)
        val fallback = mutableStateOf<Painter>(ColorPainter(Color.Gray))
        val firstResult = CompletableDeferred<Painter?>()
        val nextResult = CompletableDeferred<Painter?>()
        val largeFirst = ColorPainter(Color.Red)
        val largeNext = ColorPainter(Color.Blue)
        val missing = mutableStateOf(false)
        val expired = mutableStateOf(false)
        lateinit var shown: Painter
        compose.setContent {
            val prepare: suspend (VinylAppearance, Int) -> Painter? = remember {
                { requested, _ -> if (requested === first) firstResult.await() else nextResult.await() }
            }
            val painter = rememberRetainedVinylPainter(appearance.value, 640, fallback.value, missing.value, prepare, expired.value)
            SideEffect { shown = painter }
            Image(painter, contentDescription = null, Modifier.size(100.dp))
        }
        compose.runOnIdle { firstResult.complete(largeFirst) }
        compose.runOnIdle { assertSame(largeFirst, shown) }
        compose.runOnIdle { appearance.value = null }
        compose.runOnIdle { assertSame(largeFirst, shown) }
        compose.runOnIdle {
            appearance.value = next
            fallback.value = ColorPainter(Color.Black)
        }
        compose.runOnIdle { assertSame(largeFirst, shown) }
        compose.runOnIdle { expired.value = true }
        compose.runOnIdle { assertSame(fallback.value, shown) }
        compose.runOnIdle {
            appearance.value = null
            expired.value = false
        }
        compose.runOnIdle { assertSame(fallback.value, shown) }
        compose.runOnIdle {
            appearance.value = next
            expired.value = true
        }
        compose.runOnIdle { nextResult.complete(largeNext) }
        compose.runOnIdle { assertSame(largeNext, shown) }
        compose.runOnIdle { missing.value = true }
        compose.runOnIdle { assertSame(fallback.value, shown) }
    }

    @Test
    fun aCancelledCoverCannotPublishAfterAnotherCoverHasFinished() {
        val first = VinylAppearance("first", null, null)
        val next = VinylAppearance("next", null, null)
        val appearance = mutableStateOf<VinylAppearance?>(first)
        val delayed = CompletableDeferred<Painter?>()
        val fallback = ColorPainter(Color.Gray)
        val current = ColorPainter(Color.Blue)
        lateinit var shown: Painter
        compose.setContent {
            val prepare: suspend (VinylAppearance, Int) -> Painter? = remember {
                { requested, _ -> if (requested === first) delayed.await() else current }
            }
            val painter = rememberRetainedVinylPainter(appearance.value, 640, fallback, false, prepare)
            SideEffect { shown = painter }
            Image(painter, contentDescription = null, Modifier.size(100.dp))
        }
        compose.runOnIdle { appearance.value = next }
        compose.runOnIdle { assertSame(current, shown) }
        compose.runOnIdle { delayed.complete(ColorPainter(Color.Red)) }
        compose.runOnIdle { assertSame(current, shown) }
    }
}
