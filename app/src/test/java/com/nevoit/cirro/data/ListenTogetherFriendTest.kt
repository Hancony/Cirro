package com.nevoit.cirro.data

import com.nevoit.cirro.backend.native.NativeCirroBackend

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTogetherFriendTest {
    @Test
    fun mutual_follows_uses_the_account_scoped_endpoint_and_nested_profiles() = runBlocking {
        var requested = false
        val api = ListenTogetherApi(NativeCirroBackend, 7) { owner, request ->
            assertEquals(7L, owner)
            val payload = JSONObject(request)
            assertEquals("mutual_follows", payload.getString("operation"))
            assertEquals(0, payload.getJSONObject("params").length())
            requested = true
            JSONObject().put("ok", true).put("body", response(JSONArray()
                .put(friend(9, "好友", status = 1, online = true)))).toString()
        }
        val friends = api.mutualFollows().getOrThrow()
        assertTrue(requested)
        assertEquals(listOf(ListenTogetherFriend(9, "好友", "avatar:9", true, 1)), friends)
    }

    @Test
    fun server_order_is_preserved_and_only_existing_invites_disable_sending() {
        val friends = parseListenTogetherFriends(response(JSONArray()
            .put(friend(9, "已邀请", status = 2))
            .put(friend(7, "自己"))
            .put(friend(0, "无效"))
            .put(friend(-1, "无效"))
            .put(JSONObject().put("userInfo", JSONObject.NULL))
            .put(friend(8, "离线匹配对象", status = 3))
            .put(friend(9, "重复"))
            .put(friend(10, "未知状态", status = 200))), 7)
        assertEquals(listOf(9L, 8L, 10L), friends.map { it.userId })
        assertFalse(friends[0].canInvite)
        assertFalse(friends[1].online)
        assertTrue(friends[1].canInvite)
        assertTrue(friends[2].canInvite)
    }

    @Test
    fun missing_list_is_an_error_while_an_explicit_empty_list_is_valid() {
        assertEquals(emptyList<ListenTogetherFriend>(), parseListenTogetherFriends(response(JSONArray()), 7))
        assertThrows(JSONException::class.java) { parseListenTogetherFriends(JSONObject().put("data", JSONObject()), 7) }
        val row = friend(8, "").put("snsNickname", "好友备注")
        row.getJSONObject("userInfo").put("avatarUrl", JSONObject.NULL)
        val parsed = parseListenTogetherFriends(response(JSONArray().put(row)), 7).single()
        assertEquals("好友备注", parsed.nickname)
        assertEquals("", parsed.avatarUrl)
    }

    @Test
    fun api_failure_preserves_the_business_error_instead_of_returning_no_friends() = runBlocking {
        val api = ListenTogetherApi(NativeCirroBackend, 7) { _, _ ->
            JSONObject().put("ok", false).put("code", 301).put("message", "登录失效").toString()
        }
        val result = api.mutualFollows()
        assertTrue(result.isFailure)
        assertEquals(301L, (result.exceptionOrNull() as ListenTogetherException).code)
    }

    private fun response(rows: JSONArray) = JSONObject().put("code", 200).put("data", JSONObject().put("result", rows))

    private fun friend(id: Long, nickname: String, status: Int = 0, online: Boolean = false) = JSONObject()
        .put("userInfo", JSONObject().put("userId", id).put("nickname", nickname).put("avatarUrl", "avatar:$id"))
        .put("snsNickname", "").put("snsType", 0).put("listenStatus", status).put("online", online)
}
