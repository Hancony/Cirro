package com.nevoit.cirro.playback

import com.nevoit.cirro.data.ListenTogetherListeningTime
import com.nevoit.cirro.data.ListenTogetherRoomUser
import com.nevoit.cirro.data.ListenTogetherSessionStatus
import com.nevoit.cirro.data.model.UserProfile

internal data class ListenTogetherPlayerPresentation(
    val self: ListenTogetherRoomUser,
    val peer: ListenTogetherRoomUser?,
    val peerPending: Boolean,
    val listeningTime: ListenTogetherListeningTime?,
)

internal fun listenTogetherPlayerPresentation(
    status: ListenTogetherSessionStatus,
    ownerId: Long,
    profile: UserProfile?,
    invitedUser: ListenTogetherRoomUser?,
): ListenTogetherPlayerPresentation? {
    if (profile?.userId != ownerId || status.closed || status.roomStatus !in 1..2) return null
    val room = status.room ?: return null
    if (room.optString("roomType") != "FRIEND" || room.optString("roomId").isBlank()) return null
    val users = room.optJSONArray("roomUsers")
    var peer: ListenTogetherRoomUser? = null
    if (users != null) for (index in 0 until users.length()) {
        val user = users.optJSONObject(index) ?: continue
        val userId = user.optLong("userId")
        if (userId > 0 && userId != ownerId) {
            val invited = invitedUser?.takeIf { it.userId == userId }
            peer = ListenTogetherRoomUser(
                userId,
                user.optString("nickname").takeUnless { user.isNull("nickname") || it.isBlank() }
                    ?: invited?.nickname.orEmpty(),
                user.optString("avatarUrl").takeUnless { user.isNull("avatarUrl") || it.isBlank() }
                    ?: invited?.avatarUrl.orEmpty(),
                if (user.isNull("owner")) null else user.optBoolean("owner"),
            )
            break
        }
    }
    return ListenTogetherPlayerPresentation(
        self = ListenTogetherRoomUser(ownerId, profile.nickname, profile.avatarUrl.orEmpty(), null),
        peer = peer ?: invitedUser?.takeIf { it.userId > 0 && it.userId != ownerId },
        peerPending = status.roomStatus == 1 || status.transportPhase != "connected" || peer == null,
        listeningTime = status.listeningTime,
    )
}

internal fun formatListenTogetherDuration(durationSeconds: Long?): String {
    val seconds = durationSeconds?.coerceAtLeast(0) ?: return "—"
    val hours = seconds / 3_600
    val minutes = (seconds / 60) % 60
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$remainder"
    else "${minutes.toString().padStart(2, '0')}:$remainder"
}
