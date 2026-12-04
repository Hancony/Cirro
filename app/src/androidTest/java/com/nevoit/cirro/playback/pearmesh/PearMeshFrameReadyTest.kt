package com.nevoit.cirro.playback.pearmesh

import android.graphics.SurfaceTexture
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PearMeshFrameReadyTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun firstImagePublishesReadinessAfterDrawingAndOnlyOnce() {
        lateinit var view: PearMeshTextureView
        val notifications = mutableListOf<Boolean>()
        compose.setContent {
            AndroidView(factory = { context ->
                PearMeshTextureView(context, PearMeshState(), notifications::add).also {
                    // Drive image acquisition explicitly without starting a GL renderer.
                    it.surfaceTextureListener = null
                    view = it
                }
            }, onRelease = { it.release() })
        }

        compose.runOnUiThread {
            val texture = SurfaceTexture(false)
            try {
                view.onSurfaceTextureUpdated(texture)
                view.onSurfaceTextureUpdated(texture)
                assertTrue("Readiness changed inside the drawing callback", notifications.isEmpty())
                assertFalse(view.hasPresentedFrame)
            } finally {
                texture.release()
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(true), notifications)
            assertTrue(view.hasPresentedFrame)
        }
        compose.runOnUiThread {
            val texture = SurfaceTexture(false)
            try {
                view.onSurfaceTextureDestroyed(texture)
            } finally {
                texture.release()
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(true, false), notifications)
            assertFalse(view.hasPresentedFrame)
        }
    }

    @Test
    fun losingTheSurfaceRestoresTheFallbackAndDiscardsPendingReadiness() {
        lateinit var view: PearMeshTextureView
        val notifications = mutableListOf<Boolean>()
        compose.setContent {
            AndroidView(factory = { context ->
                PearMeshTextureView(context, PearMeshState(), notifications::add).also {
                    it.surfaceTextureListener = null
                    view = it
                }
            }, onRelease = { it.release() })
        }

        compose.runOnUiThread {
            val texture = SurfaceTexture(false)
            try {
                view.onSurfaceTextureUpdated(texture)
                view.onSurfaceTextureDestroyed(texture)
                assertFalse(view.hasPresentedFrame)
            } finally {
                texture.release()
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(false), notifications)
            assertFalse(view.hasPresentedFrame)
        }
    }

    @Test
    fun releasingTheViewDiscardsPendingReadiness() {
        lateinit var view: PearMeshTextureView
        val notifications = mutableListOf<Boolean>()
        compose.setContent {
            AndroidView(factory = { context ->
                PearMeshTextureView(context, PearMeshState(), notifications::add).also {
                    it.surfaceTextureListener = null
                    view = it
                }
            }, onRelease = { it.release() })
        }

        compose.runOnUiThread {
            val texture = SurfaceTexture(false)
            try {
                view.onSurfaceTextureUpdated(texture)
                view.release()
            } finally {
                texture.release()
            }
        }
        compose.runOnIdle {
            assertTrue("Released view published stale readiness", notifications.isEmpty())
        }
    }
}
