package com.nevoit.cirro.playback

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nevoit.cirro.data.ListenTogetherFriend
import com.nevoit.material.theme.MaterialTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListenTogetherInviteFriendsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun choosing_a_friend_disables_repeated_sends_until_delivery_finishes() {
        val shown = mutableStateOf(true)
        val sending = mutableStateOf<Long?>(null)
        val selected = mutableListOf<Long>()
        var finish: (() -> Unit)? = null
        compose.setContent {
            MaterialTheme {
                if (shown.value) ListenTogetherInviteFriendsSheet(
                    friends = listOf(
                        ListenTogetherFriend(8, "可邀请好友", "", false, 0),
                        ListenTogetherFriend(9, "已邀请好友", "", true, 2),
                    ),
                    loadError = null, invitationFailed = false,
                    invitingUserId = sending.value, enabled = sending.value == null,
                    onRetry = null,
                    onInvite = { friend, dismiss -> selected += friend.userId; sending.value = friend.userId; finish = dismiss },
                    onDismissed = { shown.value = false },
                )
            }
        }
        compose.onNodeWithText("同播共享").assertIsDisplayed()
        compose.onNodeWithText("已邀请").assertIsNotEnabled()
        compose.onNodeWithText("可邀请好友").performTouchInput { click() }
        compose.runOnIdle { assertTrue(selected.isEmpty()) }
        compose.onNodeWithText("邀请").performClick()
        compose.onNodeWithTag("listen-together-invite-sending").assertIsDisplayed()
        compose.onNodeWithTag("listen-together-invite-sending").performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(8L), selected); assertTrue(shown.value); finish?.invoke() }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(!shown.value) }
    }

    @Test
    fun friend_loading_failure_offers_retry_without_exposing_request_details() {
        var retries = 0
        compose.setContent {
            MaterialTheme {
                ListenTogetherInviteFriendsSheet(
                    friends = null, loadError = "暂时无法获取好友。", invitationFailed = false,
                    invitingUserId = null, enabled = true, onRetry = { retries++ },
                    onInvite = { _, _ -> error("No friend can be selected while loading failed") },
                    onDismissed = {},
                )
            }
        }
        compose.onNodeWithText("暂时无法获取好友。").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }
}
