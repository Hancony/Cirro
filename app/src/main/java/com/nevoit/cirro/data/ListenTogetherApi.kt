package com.nevoit.cirro.data

import com.nevoit.cirro.backend.CirroBackend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Uses the account verified by [AccountRepository]; playback progress is in milliseconds. */
class ListenTogetherApi internal constructor(
    private val backend: CirroBackend,
    val userId: Long,
    private val transport: (Long, String) -> String = backend.music::listenTogether,
) {
    init {
        require(userId > 0) { "同播共享需要已验证的登录账号" }
    }

    suspend fun execute(
        operation: ListenTogetherOperation,
        params: JSONObject = JSONObject(),
    ): Result<ListenTogetherResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val request = JSONObject().put("operation", operation.wire).put("params", params)
            decodeListenTogetherResponse(transport(userId, request.toString()))
        }
    }

    suspend fun createRoom(
        refer: String,
        inviteUserId: Long? = null,
        ext: JSONObject? = null,
    ) = execute(ListenTogetherOperation.ROOM_CREATE, JSONObject().apply {
        put("refer", refer)
        put("inviteUid", inviteUserId?.toString().orEmpty())
        ext?.let { put("extJson", it) }
    })

    suspend fun checkRoom(roomId: String) = room(ListenTogetherOperation.ROOM_CHECK, roomId)

    suspend fun status() = execute(ListenTogetherOperation.STATUS)

    suspend fun mutualFollows(): Result<List<ListenTogetherFriend>> =
        execute(ListenTogetherOperation.MUTUAL_FOLLOWS).mapCatching { response ->
            parseListenTogetherFriends(response.body, userId)
        }

    suspend fun relationStatistics(roomId: String, otherUserId: Long) =
        execute(ListenTogetherOperation.RELATION_STATISTICS, JSONObject()
            .put("roomId", roomId).put("roomUserIds", JSONArray().put(otherUserId).put(userId)))

    suspend fun songDetails(songIds: List<Long>): Result<ListenTogetherResponse> = withContext(Dispatchers.IO) {
        runCatching {
            decodeListenTogetherResponse(backend.music.listenTogetherSongs(userId, JSONArray(songIds).toString()))
        }
    }

    suspend fun accept(roomId: String, inviterId: Long, refer: String? = null) =
        execute(ListenTogetherOperation.ACCEPT, JSONObject().apply {
            put("roomId", roomId)
            put("inviterId", inviterId.toString())
            refer?.let { put("refer", it) }
        })

    suspend fun reject(roomId: String) = room(ListenTogetherOperation.INVITATION_REJECT, roomId)

    suspend fun invitationInfo(invitationVersion: Long) =
        execute(ListenTogetherOperation.INVITATION_INFO, JSONObject().put("invitationVersion", invitationVersion))

    suspend fun invite(roomId: String, acceptorId: Long, ltType: Int) =
        execute(ListenTogetherOperation.INVITE, JSONObject().apply {
            put("roomId", roomId)
            put("acceptorId", acceptorId.toString())
            put("ltType", ltType.toString())
        })

    suspend fun heartbeat(
        roomId: String,
        songId: String,
        playStatus: String,
        progressMs: Long,
        playlistVersion: List<ListenTogetherVersion>,
    ) = execute(ListenTogetherOperation.HEARTBEAT, JSONObject().apply {
        put("roomId", roomId)
        put("songId", songId)
        put("playStatus", playStatus)
        put("progress", progressMs.toString())
        put("playlistVersion", JSONArray().apply { playlistVersion.forEach { put(it.toJson()) } })
    })

    suspend fun playCommand(roomId: String, command: ListenTogetherPlayCommand) =
        execute(ListenTogetherOperation.PLAY_COMMAND, JSONObject().apply {
            put("roomId", roomId)
            put("commandInfo", command.toJson())
        })

    suspend fun playlistCommand(roomId: String, command: ListenTogetherPlaylistCommand) =
        execute(ListenTogetherOperation.SYNC_LIST_COMMAND, JSONObject().apply {
            put("roomId", roomId)
            put("playlistParam", command.toJson())
            put("clientSeq", command.clientSeq.toString())
        })

    /** The server uses the local queue snapshot to reconcile conflicts. */
    suspend fun playlist(roomId: String, local: ListenTogetherPlaylistSnapshot = ListenTogetherPlaylistSnapshot()) =
        execute(ListenTogetherOperation.SYNC_PLAYLIST_GET, JSONObject().apply {
            put("roomId", roomId)
            put("playlistParam", local.toJson())
        })

    suspend fun syncNotice(roomId: String) = room(ListenTogetherOperation.SYNC_NOTICE, roomId)

    suspend fun checkEnd(roomId: String) = room(ListenTogetherOperation.END_CHECK, roomId)

    suspend fun end(
        roomId: String,
        scene: String,
        needRecord: Boolean,
        exitType: String? = null,
        shareInfo: JSONObject? = null,
        exitReason: JSONObject? = null,
    ) = execute(ListenTogetherOperation.END, JSONObject().apply {
        put("roomId", roomId)
        put("scene", scene)
        put("needRecord", needRecord)
        exitType?.let { put("exitType", it) }
        shareInfo?.let { put("shareInfo", it) }
        exitReason?.let { put("exitReason", it) }
    })

    suspend fun reconnectInfo() = execute(ListenTogetherOperation.RECONNECT_INFO)

    suspend fun reconnectNotice(roomId: String) = room(ListenTogetherOperation.RECONNECT_NOTICE, roomId)

    suspend fun privileges(roomId: String, otherUserId: Long, songIds: List<Long>, playScene: Int? = null) =
        execute(ListenTogetherOperation.PRIVILEGE_GET, JSONObject().apply {
            put("roomId", roomId)
            put("otherUserId", otherUserId.toString())
            put("songIds", JSONArray(songIds))
            playScene?.let { put("playScene", it.toString()) }
        })

    private suspend fun room(operation: ListenTogetherOperation, roomId: String) =
        execute(operation, JSONObject().put("roomId", roomId))
}

enum class ListenTogetherOperation(val wire: String) {
    ROOM_CREATE("room_create"),
    ROOM_CHECK("room_check"),
    ACCEPT("accept"),
    STATUS("status"),
    HEARTBEAT("heartbeat"),
    PLAY_COMMAND("play_command"),
    SYNC_LIST_COMMAND("sync_list_command"),
    SYNC_PLAYLIST_GET("sync_playlist_get"),
    END("end"),
    END_CHECK("end_check"),
    INVITATION_INFO("invitation_info"),
    INVITATION_REJECT("invitation_reject"),
    INVITE("invite"),
    SYNC_NOTICE("sync_notice"),
    RECONNECT_INFO("reconnect_info"),
    RECONNECT_NOTICE("reconnect_notice"),
    MUTUAL_FOLLOWS("mutual_follows"),
    PRIVILEGE_GET("privilege_get"),
    RELATION_STATISTICS("relation_statistics"),
    PAT_REPORT("pat_report"),
    SERVICE_LINK_INFO("service_link_info"),
    SERVICE_POLL("service_poll"),
    SERVICE_ACK("service_ack"),
}

internal fun decodeListenTogetherResponse(raw: String): ListenTogetherResponse {
    val envelope = JSONObject(raw)
    val body = envelope.optJSONObject("body")
    if (!envelope.optBoolean("ok")) {
        throw ListenTogetherException(
            code = if (envelope.isNull("code")) null else envelope.getLong("code"),
            message = envelope.optString("message").ifBlank { "同播共享请求失败" },
            body = body,
        )
    }
    checkNotNull(body) { "同播共享返回缺少响应体" }
    if (body.optInt("code", -1) != 200) {
        throw ListenTogetherException(
            code = if (body.isNull("code")) null else body.getLong("code"),
            message = body.optString("message").ifBlank { body.optString("msg").ifBlank { "同播共享请求失败" } },
            body = body,
        )
    }
    return ListenTogetherResponse(body)
}
