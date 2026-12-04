package com.nevoit.cirro.playback

import com.nevoit.cirro.data.ListenTogetherRoomUser
import com.nevoit.cirro.data.ListenTogetherSessionStatus
import com.nevoit.cirro.data.model.UserProfile
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTogetherPlayerPresentationTest {
    private val self = UserProfile(7, "自己", "self-avatar")
    private val invited = ListenTogetherRoomUser(8, "受邀好友", "invited-avatar", false)

    @Test
    fun waiting_keeps_the_invited_avatar_and_marks_only_the_peer_pending() {
        val presentation = checkNotNull(listenTogetherPlayerPresentation(status(1), 7, self, invited))
        assertEquals(7, presentation.self.userId)
        assertEquals(invited, presentation.peer)
        assertTrue(presentation.peerPending)
    }

    @Test
    fun connected_uses_the_room_member_and_reconnecting_keeps_that_avatar() {
        val connected = status(2)
        connected.room!!.getJSONArray("roomUsers").put(JSONObject().put("userId", 8)
            .put("nickname", "当前好友").put("avatarUrl", "room-avatar"))
        val presentation = checkNotNull(listenTogetherPlayerPresentation(connected, 7, self, invited))
        assertFalse(presentation.peerPending)
        assertEquals("room-avatar", presentation.peer!!.avatarUrl)
        val reconnecting = checkNotNull(listenTogetherPlayerPresentation(connected.copy(transportPhase = "retry_wait"), 7, self, invited))
        assertTrue(reconnecting.peerPending)
        assertEquals(presentation.peer, reconnecting.peer)
    }

    @Test
    fun joining_with_sparse_member_details_keeps_the_invited_avatar() {
        for (avatar in listOf<Any>("", "   ", JSONObject.NULL)) {
            val connected = status(2)
            connected.room!!.getJSONArray("roomUsers").put(JSONObject().put("userId", 8)
                .put("nickname", "").put("avatarUrl", avatar))
            val presentation = checkNotNull(listenTogetherPlayerPresentation(connected, 7, self, invited))
            assertEquals("invited-avatar", presentation.peer!!.avatarUrl)
            assertEquals("受邀好友", presentation.peer.nickname)
            assertFalse(presentation.peerPending)
        }
    }

    @Test
    fun sparse_member_details_never_borrow_another_users_avatar() {
        val connected = status(2)
        connected.room!!.getJSONArray("roomUsers").put(JSONObject().put("userId", 9))
        val presentation = checkNotNull(listenTogetherPlayerPresentation(connected, 7, self, invited))
        assertEquals(9, presentation.peer!!.userId)
        assertEquals("", presentation.peer.avatarUrl)
        assertEquals("", presentation.peer.nickname)
    }

    @Test
    fun another_account_or_an_ended_session_never_displays_old_members() {
        assertNull(listenTogetherPlayerPresentation(status(2), 9, self, invited))
        assertNull(listenTogetherPlayerPresentation(status(2), 7, null, invited))
        assertNull(listenTogetherPlayerPresentation(status(0), 7, self, invited))
        assertNull(listenTogetherPlayerPresentation(status(2).copy(closed = true), 7, self, invited))
        assertNull(listenTogetherPlayerPresentation(status(2).copy(room = null), 7, self, invited))
    }

    @Test
    fun duration_formats_without_wrapping_after_an_hour() {
        assertEquals("00:00", formatListenTogetherDuration(-1))
        assertEquals("—", formatListenTogetherDuration(null))
        assertEquals("01:05", formatListenTogetherDuration(65))
        assertEquals("1:00:01", formatListenTogetherDuration(3_601))
        assertEquals("27:00:00", formatListenTogetherDuration(97_200))
    }

    @Test
    fun a_missing_peer_never_looks_ready_or_uses_the_current_users_avatar() {
        val presentation = checkNotNull(listenTogetherPlayerPresentation(status(2), 7, self,
            ListenTogetherRoomUser(7, "自己", "self-avatar", true)))
        assertNull(presentation.peer)
        assertTrue(presentation.peerPending)
    }

    private fun status(roomStatus: Int) = ListenTogetherSessionStatus(
        phase = if (roomStatus == 1) "waiting" else "connected",
        room = JSONObject().put("roomId", "room").put("roomType", "FRIEND")
            .put("roomUsers", JSONArray().put(JSONObject().put("userId", 7))),
        roomStatus = roomStatus,
        transportPhase = "connected",
    )
}
