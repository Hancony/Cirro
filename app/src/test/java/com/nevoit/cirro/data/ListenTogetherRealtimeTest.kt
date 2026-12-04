package com.nevoit.cirro.data

import com.nevoit.cirro.backend.native.NativeCirroBackend

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ListenTogetherRealtimeTest {
    @Test fun construction_is_cold() {
        ListenTogetherRealtime(NativeCirroBackend, 7) { _, _ -> error("not collected") }.events("session", 1)
    }

    @Test fun cancellation_releases_subscription_and_decodes_literal_content() = runBlocking {
        val operations = mutableListOf<String>()
        val content = "{\"type\":\"PLAY_COMMAND\"}"
        val realtime = ListenTogetherRealtime(NativeCirroBackend, 7) { user, raw ->
            assertEquals(7, user)
            val operation = JSONObject(raw).getString("operation")
            operations += operation
            val body = when (operation) {
                "subscribe" -> JSONObject().put("handle", 12)
                "poll_realtime" -> JSONObject().put("events", JSONArray().put(JSONObject().put("type", "message")
                    .put("biz_type", "chatroom_msg_im_notice_new").put("server_ext", JSONObject().put("content", content))))
                "unsubscribe" -> JSONObject()
                else -> error("unexpected $operation")
            }
            JSONObject().put("ok", true).put("body", body).toString()
        }
        val notice = realtime.events("session", 1).first() as ListenTogetherRealtimeNotice.Message
        assertEquals(content, notice.serverExt.getString("content"))
        assertEquals(listOf("subscribe", "poll_realtime", "unsubscribe"), operations)
    }

    @Test fun signed_urls_are_removed_from_failure_messages() {
        assertEquals("failed [连接地址] retry", redactRealtimeUrls("failed wss://music.163.com/socket?token=private retry"))
    }
}
