package com.nevoit.cirro.data

import org.json.JSONObject

data class ListenTogetherFriend(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val online: Boolean,
    val listenStatus: Int,
) {
    // The official friend row closes its invite page for this existing invite instead of sending again.
    val canInvite: Boolean get() = listenStatus != 2
}

internal fun parseListenTogetherFriends(body: JSONObject, ownerId: Long): List<ListenTogetherFriend> {
    require(ownerId > 0)
    val result = body.getJSONObject("data").getJSONArray("result")
    val seen = mutableSetOf<Long>()
    return buildList {
        for (index in 0 until result.length()) {
            val entry = result.optJSONObject(index) ?: continue
            val profile = entry.optJSONObject("userInfo") ?: continue
            val userId = profile.optLong("userId")
            if (userId <= 0 || userId == ownerId || !seen.add(userId)) continue
            val nickname = profile.friendText("nickname").takeIf { it.isNotBlank() }
                ?: entry.friendText("snsNickname").takeIf { it.isNotBlank() }
                ?: userId.toString()
            add(ListenTogetherFriend(
                userId = userId,
                nickname = nickname,
                avatarUrl = profile.friendText("avatarUrl"),
                online = entry.optBoolean("online"),
                listenStatus = entry.optInt("listenStatus", 0),
            ))
        }
    }
}

private fun JSONObject.friendText(name: String): String = if (isNull(name)) "" else optString(name)
