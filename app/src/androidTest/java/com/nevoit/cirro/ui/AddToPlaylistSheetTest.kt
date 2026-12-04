package com.nevoit.cirro.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.nevoit.cirro.data.model.Playlist
import com.nevoit.material.theme.MaterialTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AddToPlaylistSheetTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun searchFiltersPlaylistsAndHidesCreateWhileFocusedOrNonempty() {
        compose.setContent {
            MaterialTheme(darkTheme = false) {
                AddToPlaylistSheet(
                    state = SongMenuViewModel.UiState(playlists = playlists),
                    onRetry = {},
                    onAdd = {},
                    onDismissed = {},
                )
            }
        }
        compose.onNodeWithText("查找播放列表").assertExists()
        compose.onNodeWithText("新建播放列表").assertExists()
        compose.onNodeWithTag("library-song-search-input").performClick()
        compose.onNodeWithText("新建播放列表").assertDoesNotExist()
        compose.onNodeWithTag("library-song-search-input").performTextInput("夜晚")
        compose.onNodeWithText("夜晚散步").assertExists()
        compose.onNodeWithText("通勤路上").assertDoesNotExist()
        compose.onNodeWithTag("library-song-search-input").performTextReplacement("不存在")
        compose.onNodeWithText("没有找到匹配的播放列表").assertExists()
        compose.onNodeWithText("新建播放列表").assertDoesNotExist()
        compose.onNodeWithContentDescription("清除内容").performClick()
        compose.onNodeWithText("通勤路上").assertExists()
        compose.onNodeWithText("新建播放列表").assertDoesNotExist()
        compose.onNodeWithContentDescription("关闭搜索").performClick()
        compose.onNodeWithText("新建播放列表").assertExists()
    }

    @Test
    @OptIn(ExperimentalLayoutApi::class)
    fun backHidesTheKeyboardThenExitsSearchBeforeClosingTheSheet() {
        lateinit var back: OnBackPressedDispatcher
        var dismissed = false
        var imeVisible = false
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            imeVisible = WindowInsets.isImeVisible
            MaterialTheme(darkTheme = false) {
                AddToPlaylistSheet(
                    state = SongMenuViewModel.UiState(playlists = playlists),
                    onRetry = {},
                    onAdd = {},
                    onDismissed = { dismissed = true },
                )
            }
        }
        compose.onNodeWithTag("library-song-search-input").performClick().performTextInput("夜晚")
        compose.waitUntil(timeoutMillis = 5_000) { imeVisible }
        compose.runOnIdle { back.onBackPressed() }
        compose.waitUntil(timeoutMillis = 5_000) { !imeVisible }
        compose.onNodeWithTag("library-song-search-input").assertTextEquals("夜晚")
        compose.onNodeWithText("新建播放列表").assertDoesNotExist()
        compose.runOnIdle { assertFalse(dismissed) }
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithTag("library-song-search-input").assertTextEquals("").assertIsNotFocused()
        compose.onNodeWithText("新建播放列表").assertExists()
        compose.onNodeWithText("通勤路上").assertExists()
        compose.runOnIdle { assertFalse(dismissed) }
        compose.runOnIdle { back.onBackPressed() }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun selectingAPlaylistClosesTheSheetWithoutWaitingForTheAdd() {
        var selected: Long? = null
        var dismissed = false
        compose.setContent {
            MaterialTheme(darkTheme = false) {
                AddToPlaylistSheet(
                    state = SongMenuViewModel.UiState(playlists = playlists),
                    onRetry = {},
                    onAdd = { playlist ->
                        selected = playlist.id
                    },
                    onDismissed = { dismissed = true },
                )
            }
        }
        compose.onNodeWithText("夜晚散步").performClick()
        compose.runOnIdle {
            assertEquals(1L, selected)
        }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    private val playlists = listOf(
        Playlist(1L, name = "夜晚散步", trackCount = 10),
        Playlist(2L, name = "通勤路上", trackCount = 20),
    )
}
