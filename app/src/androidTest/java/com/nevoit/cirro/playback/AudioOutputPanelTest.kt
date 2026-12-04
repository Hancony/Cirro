package com.nevoit.cirro.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.nevoit.material.theme.MaterialTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AudioOutputPanelTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun squarePanelShowsMetadataAndAppliesVolumeOnlyToTheCurrentDevice() {
        val devices = mutableStateOf(listOf(
            AudioOutputDevice("speaker", "本机", AudioOutputKind.Speaker, true, 5, 10, true),
            AudioOutputDevice("headset", "耳机", AudioOutputKind.Bluetooth, false, 5, 10, true),
        ))
        var selected: String? = null
        var adjusted: Pair<String, Float>? = null
        compose.setContent {
            MaterialTheme(darkTheme = true) {
                Box(Modifier.size(320.dp).testTag("square")) {
                    AudioOutputPanelContent(
                        song = NowPlaying(1, "测试歌曲", "测试艺人", null),
                        devices = devices.value,
                        tint = ColorProducer { Color.White },
                        selectedColor = ColorProducer { Color.DarkGray },
                        selectedTint = ColorProducer { Color.White },
                        onSelect = { selected = it },
                        onVolume = { id, value -> adjusted = id to value },
                        bluetoothPermissionNeeded = false,
                        requestBluetoothPermission = {},
                        spectrum = {},
                    )
                }
            }
        }
        val bounds = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "音频输出"))
            .fetchSemanticsNode().boundsInRoot
        assertEquals(bounds.width, bounds.height, 0.1f)
        compose.onNodeWithText("测试歌曲").assertIsDisplayed()
        compose.onNodeWithText("测试艺人").assertIsDisplayed()
        compose.onNodeWithContentDescription("手机音量").performSemanticsAction(SemanticsActions.SetProgress) { it(0.8f) }
        compose.runOnIdle { assertEquals("speaker" to 0.8f, adjusted) }
        compose.onNodeWithText("耳机").performClick()
        compose.runOnIdle { assertEquals("headset", selected) }
        // A transfer request leaves the actual selection unchanged until the router reports it.
        compose.onNodeWithContentDescription("手机音量").assertIsDisplayed()
        compose.runOnIdle {
            devices.value = devices.value.map { it.copy(selected = it.id == "headset") }
        }
        compose.onNodeWithContentDescription("耳机音量").performTouchInput { click(center) }
        compose.runOnIdle { assertEquals("headset" to 0.5f, adjusted) }
    }

    @Test
    fun fixedVolumeOutputDoesNotExposeAnAdjustableSlider() {
        compose.setContent {
            MaterialTheme(darkTheme = false) {
                Box(Modifier.size(320.dp)) {
                    AudioOutputPanelContent(
                        song = null,
                        devices = listOf(AudioOutputDevice("hdmi", "显示器", AudioOutputKind.Hdmi, true, 1, 1, false)),
                        tint = ColorProducer { Color.Black },
                        selectedColor = ColorProducer { Color.LightGray },
                        selectedTint = ColorProducer { Color.Black },
                        onSelect = {}, onVolume = { _, _ -> error("Fixed volume route was adjusted") },
                        bluetoothPermissionNeeded = false, requestBluetoothPermission = {}, spectrum = {},
                    )
                }
            }
        }
        compose.onNodeWithText("固定音量").assertIsDisplayed()
        compose.onNodeWithContentDescription("显示器音量").assertDoesNotExist()
    }
}
