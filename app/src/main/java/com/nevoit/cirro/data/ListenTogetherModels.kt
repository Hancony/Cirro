package com.nevoit.cirro.data

import org.json.JSONArray
import org.json.JSONObject

data class ListenTogetherVersion(val userId: Long, val version: Long) {
    fun toJson(): JSONObject = JSONObject().put("userId", userId).put("version", version)
}

data class ListenTogetherPlayCommand(
    val commandType: String,
    val progressMs: Long,
    val playStatus: String,
    val formerSongId: String,
    val targetSongId: String,
    val clientSeq: Int,
    val ignoreUserIds: List<Long>? = null,
    val serverSeq: Long? = null,
    val userId: Long? = null,
    val triggerType: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("commandType", commandType)
        put("progress", progressMs)
        put("playStatus", playStatus)
        put("formerSongId", formerSongId)
        put("targetSongId", targetSongId)
        put("clientSeq", clientSeq)
        ignoreUserIds?.let { put("ignoreUserId", JSONArray(it)) }
        serverSeq?.let { put("serverSeq", it) }
        userId?.let { put("userId", it) }
        triggerType?.let { put("triggerType", it) }
    }

    companion object {
        fun fromJson(value: JSONObject) = ListenTogetherPlayCommand(
            commandType = value.optString("commandType"),
            progressMs = value.optLong("progress"),
            playStatus = value.optString("playStatus"),
            formerSongId = value.optString("formerSongId"),
            targetSongId = value.optString("targetSongId"),
            clientSeq = value.optInt("clientSeq"),
            ignoreUserIds = value.optJSONArray("ignoreUserId")?.let { array ->
                List(array.length()) { array.getLong(it) }
            },
            serverSeq = value.nullableLong("serverSeq"),
            userId = value.nullableLong("userId"),
            triggerType = value.nullableString("triggerType"),
        )
    }
}

data class ListenTogetherPlaylistCommand(
    val commandType: String,
    val version: List<ListenTogetherVersion>,
    val anchorSongId: String,
    val anchorPosition: Int,
    val randomList: List<String>,
    val displayList: List<String>,
    val clientSeq: Int,
    val playMode: String? = null,
    val listMode: String? = null,
    val listModeParam: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("commandType", commandType)
        put("version", JSONArray().apply { version.forEach { put(it.toJson()) } })
        put("anchorSongId", anchorSongId)
        put("anchorPosition", anchorPosition)
        put("randomList", JSONArray(randomList))
        put("displayList", JSONArray(displayList))
        put("clientSeq", clientSeq)
        playMode?.let { put("playMode", it) }
        listMode?.let { put("listMode", it) }
        listModeParam?.let { put("listModeParam", it) }
    }
}

data class ListenTogetherPlaylistSnapshot(
    val anchorSongId: String? = null,
    val anchorPosition: Int = 0,
    val playMode: String? = null,
    val displayList: List<String>? = null,
    val randomList: List<String>? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("anchorPosition", anchorPosition)
        anchorSongId?.let { put("anchorSongId", it) }
        playMode?.let { put("playMode", it) }
        displayList?.let { put("displayList", JSONArray(it)) }
        randomList?.let { put("randomList", JSONArray(it)) }
    }
}

/** Preserves unknown fields and business result types for future UI integration. */
class ListenTogetherResponse(val body: JSONObject) {
    val data: JSONObject? get() = body.optJSONObject("data")
    val type: String? get() = data?.nullableString("type")
    val status: String? get() = data?.nullableString("status")
    val inRoom: Boolean? get() = data?.nullableBoolean("inRoom")
    val serverTimeMs: Long? get() = data?.nullableLong("time")
    val result: Boolean? get() = when {
        body.opt("data") is Boolean -> body.getBoolean("data")
        data?.has("isResult") == true -> data?.nullableBoolean("isResult")
        else -> data?.nullableBoolean("result")
    }
    val roomInfo: ListenTogetherRoom? get() = data?.optJSONObject("roomInfo")?.let(ListenTogetherRoom::fromJson)
    val playCommand: ListenTogetherPlayCommand? get() =
        data?.optJSONObject("playCommand")?.let(ListenTogetherPlayCommand::fromJson)
    val playlist: ListenTogetherPlaylist? get() = data?.optJSONObject("playlist")?.let(ListenTogetherPlaylist::fromJson)
    val reconnectInfo: ListenTogetherReconnectInfo? get() = data?.let(ListenTogetherReconnectInfo::fromJson)
}

class ListenTogetherException(
    val code: Long?,
    override val message: String,
    val body: JSONObject?,
) : IllegalStateException(message)

data class ListenTogetherRoomUser(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String,
    val owner: Boolean?,
)

data class ListenTogetherRoom(
    val roomId: String,
    val creatorId: Long?,
    val roomType: String?,
    val ltType: Int?,
    val chatRoomId: String?,
    val imType: String?,
    val roomRtcType: String?,
    val agoraChannelId: Long?,
    val roomCreateTime: Long?,
    val roomStatus: Int?,
    val roomCanJoin: Boolean?,
    val roomEnd: Boolean?,
    val mainDevice: Boolean?,
    val supportMultiDeviceReconnect: Boolean?,
    val users: List<ListenTogetherRoomUser>,
) {
    companion object {
        fun fromJson(value: JSONObject) = ListenTogetherRoom(
            roomId = value.getString("roomId"),
            creatorId = value.nullableLong("creatorId"),
            roomType = value.nullableString("roomType"),
            ltType = if (value.isNull("ltType")) null else value.getInt("ltType"),
            chatRoomId = value.nullableString("chatRoomId"),
            imType = value.nullableString("imType"),
            roomRtcType = value.nullableString("roomRTCType"),
            agoraChannelId = value.nullableLong("agoraChannelId"),
            roomCreateTime = value.nullableLong("roomCreateTime"),
            roomStatus = if (value.isNull("roomStatus")) null else value.getInt("roomStatus"),
            roomCanJoin = value.nullableBoolean("roomCanJoin"),
            roomEnd = value.nullableBoolean("roomEnd"),
            mainDevice = value.nullableBoolean("mainDevice"),
            supportMultiDeviceReconnect = value.nullableBoolean("supportMultiDeviceReconnect"),
            users = value.optJSONArray("roomUsers")?.let { array ->
                List(array.length()) { index ->
                    val user = array.getJSONObject(index)
                    ListenTogetherRoomUser(
                        userId = user.getLong("userId"),
                        nickname = user.optString("nickname"),
                        avatarUrl = user.optString("avatarUrl"),
                        owner = user.nullableBoolean("owner"),
                    )
                }
            }.orEmpty(),
        )
    }
}

data class ListenTogetherListDelta(
    val changed: Boolean?,
    val result: List<String>?,
    val recommendedSongIds: List<String>?,
) {
    companion object {
        fun fromJson(value: JSONObject) = ListenTogetherListDelta(
            changed = value.nullableBoolean("changed"),
            result = value.optJSONArray("result")?.strings(),
            recommendedSongIds = value.optJSONArray("rcmdSongIds")?.strings(),
        )
    }
}

data class ListenTogetherPlaylist(
    val replace: Boolean?,
    val displayList: ListenTogetherListDelta?,
    val randomList: ListenTogetherListDelta?,
    val version: List<ListenTogetherVersion>,
    val playMode: String?,
    val listMode: String?,
    val listModeParam: String?,
) {
    companion object {
        fun fromJson(value: JSONObject) = ListenTogetherPlaylist(
            replace = value.nullableBoolean("replace"),
            displayList = value.optJSONObject("displayList")?.let(ListenTogetherListDelta::fromJson),
            randomList = value.optJSONObject("randomList")?.let(ListenTogetherListDelta::fromJson),
            version = value.optJSONArray("version")?.let { array ->
                List(array.length()) { index ->
                    val entry = array.getJSONObject(index)
                    ListenTogetherVersion(entry.getLong("userId"), entry.getLong("version"))
                }
            }.orEmpty(),
            playMode = value.nullableString("playMode"),
            listMode = value.nullableString("listMode"),
            listModeParam = value.nullableString("listModeParam"),
        )
    }
}

data class ListenTogetherReconnectInfo(
    val roomId: String?,
    val roomType: String?,
    val canReconnect: Boolean?,
    val mainDevice: Boolean?,
    val needDeviceReconnectConfirm: Boolean?,
    val lastConnectDeviceId: String?,
    val lastConnectDeviceName: String?,
    val supportMultiDeviceReconnect: Boolean?,
) {
    companion object {
        fun fromJson(value: JSONObject) = ListenTogetherReconnectInfo(
            roomId = value.nullableString("roomId"),
            roomType = value.nullableString("roomType"),
            canReconnect = value.nullableBoolean("canReconnect"),
            mainDevice = value.nullableBoolean("mainDevice"),
            needDeviceReconnectConfirm = value.nullableBoolean("needDeviceReconnectConfirm"),
            lastConnectDeviceId = value.nullableString("lastConnectDeviceId"),
            lastConnectDeviceName = value.nullableString("lastConnectDeviceName"),
            supportMultiDeviceReconnect = value.nullableBoolean("supportMultiDeviceReconnect"),
        )
    }
}

private fun JSONObject.nullableString(key: String): String? = if (isNull(key)) null else getString(key)
private fun JSONObject.nullableLong(key: String): Long? = if (isNull(key)) null else getLong(key)
private fun JSONObject.nullableBoolean(key: String): Boolean? = if (isNull(key)) null else getBoolean(key)
private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }
