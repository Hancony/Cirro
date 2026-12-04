package com.nevoit.cirro.playback

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

class PlayerSquareCoverArtworkTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun openingUsesTheCurrentThumbnailAndNeverDowngradesAnAvailableLargeCover() {
        val artwork = PlayerStaticCoverArtwork(initialMotion = false)
        val expanded = mutableStateOf<PlayerArtwork?>(null)
        val small = mutableStateOf(PlayerArtwork("cover", Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)))
        val holding = mutableStateOf(false)
        val placeholder = ColorPainter(Color.Gray)
        compose.setContent {
            rememberPlayerSquareCover("cover", artwork, false, holding, 48, expanded.value, placeholder, true, small.value)
        }
        val preview = compose.runOnIdle { artwork.painter }
        compose.runOnIdle { assertNotSame(placeholder, preview) }
        compose.runOnIdle {
            expanded.value = PlayerArtwork("cover", Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888))
        }
        val large = compose.runOnIdle { artwork.painter }
        compose.runOnIdle {
            assertNotSame(preview, large)
            small.value = PlayerArtwork("cover", Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888))
        }
        compose.runOnIdle { assertSame(large, artwork.painter) }
        compose.runOnIdle { expanded.value = null }
        compose.runOnIdle { assertSame(large, artwork.painter) }
    }

    @Test
    fun pendingArtworkUsesAPlaceholderOnOpeningAndReleasesThePreviousCoverAtTheDeadline() {
        val artwork = PlayerStaticCoverArtwork(initialMotion = false)
        val cover = mutableStateOf("first")
        val expanded = mutableStateOf<PlayerArtwork?>(null)
        val expired = mutableStateOf(false)
        val holding = mutableStateOf(false)
        val placeholder = ColorPainter(Color.Gray)
        compose.setContent {
            rememberPlayerSquareCover(cover.value, artwork, false, holding, 48, expanded.value, placeholder, expired.value)
        }
        compose.runOnIdle { assertSame(placeholder, artwork.painter) }
        compose.runOnIdle {
            expanded.value = PlayerArtwork("first", Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888))
        }
        val first = compose.runOnIdle { artwork.painter }
        compose.runOnIdle { assertNotSame(placeholder, first) }
        compose.runOnIdle {
            cover.value = "next"
            expanded.value = null
        }
        compose.runOnIdle { assertSame(first, artwork.painter) }
        compose.runOnIdle { expired.value = true }
        compose.runOnIdle { assertSame(placeholder, artwork.painter) }
        compose.runOnIdle {
            expanded.value = PlayerArtwork("next", Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888))
        }
        compose.runOnIdle {
            assertNotSame(placeholder, artwork.painter)
            assertNotSame(first, artwork.painter)
        }
    }
}
