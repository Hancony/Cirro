package com.nevoit.cirro.data

import com.nevoit.cirro.backend.CirroBackend

import android.os.SystemClock
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

data class ListenTogetherSessionKey(
    val userId: Long,
    val generation: Long,
    val roomId: String,
    val sessionId: String,
)

data class ListenTogetherEligibility(val allowed: Boolean, val failureType: String? = null)

data class ListenTogetherTrialWindow(val startMs: Long, val endMs: Long)

enum class ListenTogetherCommandSource(val wire: String) {
    LOCAL("local"), REMOTE("remote"), SELF_ECHO("self_echo"), SYNCHRONIZATION("synchronization"),
}

/** Room common privileges and audio/network policy must come from the actual player. */
data class ListenTogetherPlayerSnapshot(
    val currentSongId: String?,
    val positionMs: Long,
    val durationMs: Long?,
    val paused: Boolean,
    val displayList: List<String>,
    val randomList: List<String>,
    val playMode: String,
    val currentIndex: Int,
    val canNetworkForPlay: Boolean,
    val localDataSourceSongId: String?,
    val remotePlayIntercepted: Boolean,
    val hasAudioFocus: Boolean,
    val canExecutePlayerCommands: Boolean,
    val networkConnected: Boolean,
    val commonPlayableSongIds: List<String>?,
    val trialWindows: Map<String, ListenTogetherTrialWindow>,
    val roomInvalidExitSuppressed: Boolean = false,
    val foreground: Boolean = false,
) {
    fun toNativeJson(): JSONObject = JSONObject().apply {
        put("current_song_id", currentSongId ?: JSONObject.NULL)
        put("position_ms", positionMs)
        put("duration_ms", durationMs ?: JSONObject.NULL)
        put("paused", paused)
        put("display_list", JSONArray(displayList))
        put("random_list", JSONArray(randomList))
        put("play_mode", playMode)
        put("current_index", currentIndex)
        put("can_network_for_play", canNetworkForPlay)
        put("local_data_source_song_id", localDataSourceSongId ?: JSONObject.NULL)
        put("remote_play_intercepted", remotePlayIntercepted)
        put("has_audio_focus", hasAudioFocus)
        put("foreground", foreground)
        put("can_execute_player_commands", canExecutePlayerCommands)
        put("network_connected", networkConnected)
        put("room_invalid_exit_suppressed", roomInvalidExitSuppressed)
        put("common_playable_song_ids", commonPlayableSongIds?.let(::JSONArray) ?: JSONObject.NULL)
        put("trial_windows", JSONObject().apply {
            trialWindows.forEach { (id, window) ->
                put(id, JSONObject().put("start_ms", window.startMs).put("end_ms", window.endMs))
            }
        })
    }

    fun playlistSnapshot(): JSONObject = ListenTogetherPlaylistSnapshot(
        anchorSongId = currentSongId,
        anchorPosition = currentIndex,
        playMode = playMode,
        displayList = displayList,
        randomList = randomList,
    ).toJson()
}

/** Implementations must scope every effect to its key and preserve action.source on player callbacks. */
interface ListenTogetherSessionHost {
    fun currentUserId(): Long?
    fun currentDeviceId(): String
    suspend fun playerSnapshot(): ListenTogetherPlayerSnapshot
    suspend fun checkPlayerEligibility(): ListenTogetherEligibility
    suspend fun enterMode(session: ListenTogetherSessionKey, canonical: JSONObject?)
    suspend fun executePlayerAction(session: ListenTogetherSessionKey, action: JSONObject)
    suspend fun cacheSongDetails(session: ListenTogetherSessionKey, songs: List<JSONObject>)
    suspend fun updateCommonPrivileges(session: ListenTogetherSessionKey, policy: JSONObject)
    suspend fun persistRoom(session: ListenTogetherSessionKey, room: JSONObject, status: Int)
    suspend fun persistVersions(session: ListenTogetherSessionKey, versions: JSONArray)
    suspend fun clearRoomState(session: ListenTogetherSessionKey)
    suspend fun exitMode(session: ListenTogetherSessionKey)
}

data class ListenTogetherDeviceConfirmation(
    val userId: Long,
    val generation: Long,
    val roomId: String,
    val deviceName: String,
    val takenOver: Boolean,
)

enum class ListenTogetherDeviceDecision(val wire: String) {
    RESUME("resume"), KEEP_REMOTE("keep_remote"), END_REMOTE("end_remote"),
}

data class ListenTogetherSessionStatus(
    val phase: String = "idle",
    val room: JSONObject? = null,
    val generation: Long = 0,
    val roomStatus: Int = 0,
    val confirmation: ListenTogetherDeviceConfirmation? = null,
    val issue: String? = null,
    val closed: Boolean = false,
    val transportPhase: String = "idle",
    val listeningTime: ListenTogetherListeningTime? = null,
    val requestPending: Boolean = false,
)

sealed interface ListenTogetherSessionNotice {
    data class Transport(val phase: String) : ListenTogetherSessionNotice
    data class DeviceConfirmation(val value: ListenTogetherDeviceConfirmation) : ListenTogetherSessionNotice
    data class InvitationResult(val delivered: Boolean, val body: JSONObject) : ListenTogetherSessionNotice
    data class Rejected(val reason: String, val body: Any?) : ListenTogetherSessionNotice
    data class Error(val message: String, val code: Long? = null) : ListenTogetherSessionNotice
    data class RoomStatus(val session: ListenTogetherSessionKey, val status: Int) : ListenTogetherSessionNotice
    data class UnknownMessage(val event: JSONObject) : ListenTogetherSessionNotice
    data class Pat(val targetUserId: Long) : ListenTogetherSessionNotice
    data class Invitation(val body: JSONObject) : ListenTogetherSessionNotice
    data class BusinessNotification(val topic: String, val body: JSONObject) : ListenTogetherSessionNotice
    data object AdmissionCancellationPending : ListenTogetherSessionNotice
}

/** Rust owns the session; this adapter answers Android/player calls and exposes UI flows. */
class ListenTogetherSession internal constructor(
    private val backend: CirroBackend,
    val userId: Long,
    private val host: ListenTogetherSessionHost,
    parentScope: CoroutineScope,
    config: JSONObject = JSONObject(),
    lifecycleConfig: JSONObject = JSONObject(),
    privilegeConfig: JSONObject = JSONObject(),
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    private val onDiagnostic: (String) -> Unit = {},
    private val transport: (Long, String) -> String = backend.music::listenTogetherRuntime,
) : Closeable {
    init { require(userId > 0) }
    private val configuration = JSONObject().put("sync", JSONObject(config.toString()))
        .put("lifecycle", JSONObject(lifecycleConfig.toString()))
        .put("privileges", JSONObject(privilegeConfig.toString()))
    private val owner = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + owner)
    private val mutex = Mutex()
    private val closed = AtomicBoolean(false)
    private val ids = AtomicLong()
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<JSONObject>>()
    @Volatile private var handle = 0L
    private var pump: Job? = null
    private var nativeFinished = false
    private val mutableState = MutableStateFlow(ListenTogetherSessionStatus())
    private val mutableNotices = MutableSharedFlow<ListenTogetherSessionNotice>(
        extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val state: StateFlow<ListenTogetherSessionStatus> = mutableState.asStateFlow()
    val notices: SharedFlow<ListenTogetherSessionNotice> = mutableNotices.asSharedFlow()

    suspend fun createInvite(refer: String, inviteeId: Long? = null, ext: JSONObject? = null): Result<Unit> =
        submit("create", JSONObject().put("refer", refer).put("invitee_id", inviteeId ?: JSONObject.NULL)
            .put("ext_json", ext ?: JSONObject.NULL))

    suspend fun accept(roomId: String, inviterId: Long, refer: String? = null): Result<Unit> =
        submit("accept", JSONObject().put("room_id", roomId).put("inviter_id", inviterId)
            .put("refer", refer ?: JSONObject.NULL))

    suspend fun restore(localDeviceId: String): Result<Unit> =
        submit("restore", JSONObject().put("local_device_id", localDeviceId))

    suspend fun checkStatus(localDeviceId: String): Result<Unit> =
        submit("check_status", JSONObject().put("local_device_id", localDeviceId))

    suspend fun checkPeerPresence(): Result<Unit> = submit("check_peer_presence")

    suspend fun pat(self: Boolean): Result<Unit> = submit("pat", JSONObject().put("selfPat", self))

    suspend fun status(): Result<ListenTogetherResponse> = safeResult {
        ListenTogetherResponse(sendCommand("status", JSONObject()))
    }

    suspend fun leave(scene: String, exitReason: JSONObject? = null): Result<Unit> =
        submit("leave", JSONObject().put("scene", scene).put("exit_reason", exitReason ?: JSONObject.NULL))

    suspend fun decideDevice(confirmation: ListenTogetherDeviceConfirmation, decision: ListenTogetherDeviceDecision): Result<Unit> =
        submit("device_decision", JSONObject().put("session", sessionJson(confirmation.userId, confirmation.generation))
            .put("decision", decision.wire))

    /** For the application's independent device-takeover notification route; no message type is guessed here. */
    suspend fun deviceTakenOver(roomId: String, deviceName: String): Result<Unit> =
        submit("device_taken_over", JSONObject().put("room_id", roomId).put("device_name", deviceName))

    suspend fun localPlayback(
        commandType: String,
        formerSongId: String? = null,
        progressMs: Long? = null,
        automatic: Boolean = false,
        source: ListenTogetherCommandSource = ListenTogetherCommandSource.LOCAL,
    ): Result<Unit> = submit("local_playback", JSONObject().put("operation", commandType)
        .put("former_song_id", formerSongId ?: JSONObject.NULL).put("progress_ms", progressMs ?: JSONObject.NULL)
        .put("automatic", automatic).put("source", source.wire))

    /** mutation follows sync::PlaylistMutation; the player snapshot must reflect the completed local edit. */
    suspend fun localPlaylist(mutation: JSONObject, source: ListenTogetherCommandSource = ListenTogetherCommandSource.LOCAL): Result<Unit> =
        submit("local_playlist", JSONObject().put("mutation", mutation).put("source", source.wire))

    suspend fun replaceQueue(reportPlayback: Boolean = true): Result<Unit> = localPlaylist(
        JSONObject().put("type", "replace").put("report_playback", reportPlayback)
            .put("list_mode", JSONObject.NULL).put("list_mode_param", JSONObject.NULL),
    )

    suspend fun audioFocusLost(): Result<Unit> = submit("audio_focus_lost")
    suspend fun dispatchAfterFocusChange(): Result<Unit> = submit("dispatch")
    suspend fun foregroundResumed(): Result<Unit> = submit("foreground_resumed")
    suspend fun checkTrialBoundary(): Result<Unit> = submit("check_trial_boundary")
    suspend fun privilegesUpdated(): Result<Unit> = submit("privileges_updated")
    suspend fun refreshPrivileges(onMusicStart: Boolean = false): Result<Unit> =
        submit("refresh_privileges", JSONObject().put("on_music_start", onMusicStart))
    suspend fun musicStarted(): Result<Unit> = refreshPrivileges(onMusicStart = true)
    suspend fun networkReconnected(): Result<Unit> = submit("network_reconnected")

    private suspend fun submit(name: String, params: JSONObject = JSONObject()): Result<Unit> =
        safeResult<Unit> { sendCommand(name, params) }

    private suspend fun sendCommand(name: String, params: JSONObject): JSONObject {
        ensureOwner()
        val session = mutex.withLock {
            ensureOwner()
            withContext(NonCancellable) {
                if (handle == 0L) {
                    handle = call(JSONObject().put("operation", "create")
                        .put("config", JSONObject(configuration.toString()).put("now_ms", nowMs()))).getLong("handle")
                    pump = scope.launch(start = CoroutineStart.UNDISPATCHED) { receiveEvents(handle) }
                }
            }
            handle
        }
        val id = ids.incrementAndGet()
        val completion = CompletableDeferred<JSONObject>()
        pending[id] = completion
        try {
            ensureOwner()
            call(JSONObject().put("operation", "send").put("handle", session).put("input", JSONObject()
                .put("type", "command").put("id", id).put("name", name).put("params", JSONObject(params.toString()))))
            val response = completion.await()
            if (!response.optBoolean("ok")) throw decodeRuntimeError(response)
            return response.optJSONObject("body") ?: JSONObject()
        } finally { pending.remove(id) }
    }

    private suspend fun receiveEvents(session: Long) {
        try {
            while (currentCoroutineContext().isActive) {
                if (dispatch(call(JSONObject().put("operation", "poll").put("handle", session)))) break
            }
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) {
            mutableNotices.emit(ListenTogetherSessionNotice.Error(redactRealtimeUrls(error.message.orEmpty()), (error as? ListenTogetherException)?.code))
        } finally {
            withContext(NonCancellable) {
                try {
                    call(JSONObject().put("operation", "close").put("handle", session))
                    if (!nativeFinished) withTimeoutOrNull(4_000) {
                        while (!dispatch(call(JSONObject().put("operation", "poll").put("handle", session)))) { /* drain platform cleanup */ }
                    }
                } finally {
                    try { call(JSONObject().put("operation", "release").put("handle", session)) }
                    finally {
                        closed.set(true)
                        mutableState.value = mutableState.value.copy(closed = true,
                            listeningTime = mutableState.value.listeningTime?.update(false, nowMs()))
                        pending.values.forEach { it.completeExceptionally(IllegalStateException("同播共享会话已关闭")) }
                        owner.cancel()
                    }
                }
            }
        }
    }

    private suspend fun dispatch(batch: JSONObject): Boolean {
        val events = batch.getJSONArray("events")
        var finished = false
        for (index in 0 until events.length()) {
            val event = events.getJSONObject(index)
            when (event.getString("type")) {
                "host" -> {
                    // The actor awaits each platform result; eligibility may run beside an in-flight request.
                    if (owner.isActive && !closed.get()) scope.launch { answerHost(event) }
                    else answerHost(event)
                }
                "command_result" -> pending[event.getLong("id")]?.complete(event)
                "state" -> mutableState.value = decodeSessionStatus(event.getJSONObject("value"))
                "notice" -> decodeSessionNotice(event.getJSONObject("value"))?.let { mutableNotices.emit(it) }
                "diagnostic" -> onDiagnostic(event.getString("message"))
                "closed" -> { nativeFinished = true; finished = true }
            }
        }
        return finished
    }

    private suspend fun answerHost(event: JSONObject) {
        val operation = event.getString("operation")
        val response = JSONObject().put("type", "reply").put("id", event.getLong("id"))
        try {
            if (operation != "exit_mode") ensureOwner()
            val params = event.optJSONObject("params")
            val key = params?.optJSONObject("session")?.let(::decodeSessionKey)
            val value = params?.opt("value")?.takeUnless { it == JSONObject.NULL }
            val result: Any? = when (operation) {
                "snapshot" -> host.playerSnapshot().toNativeJson()
                "device_id" -> host.currentDeviceId()
                "eligibility" -> host.checkPlayerEligibility().let {
                    JSONObject().put("allowed", it.allowed).put("failure_type", it.failureType ?: JSONObject.NULL)
                }
                "enter_mode" -> { host.enterMode(checkNotNull(key), value as? JSONObject); null }
                "player" -> { host.executePlayerAction(checkNotNull(key), value as JSONObject); null }
                "cache_songs" -> { val songs = value as JSONArray; host.cacheSongDetails(checkNotNull(key), List(songs.length()) { songs.getJSONObject(it) }); null }
                "privileges" -> { host.updateCommonPrivileges(checkNotNull(key), value as JSONObject); null }
                "persist_room" -> { val room = value as JSONObject; host.persistRoom(checkNotNull(key), room.getJSONObject("room"), room.getInt("status")); null }
                "persist_versions" -> { host.persistVersions(checkNotNull(key), value as JSONArray); null }
                "clear_room" -> { host.clearRoomState(checkNotNull(key)); null }
                "exit_mode" -> { host.exitMode(checkNotNull(key)); null }
                else -> error("未知同播共享平台操作")
            }
            if (operation != "exit_mode") ensureOwner()
            response.put("ok", true).put("body", result ?: JSONObject.NULL)
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) {
            response.put("ok", false).put("message", redactRealtimeUrls(error.message.orEmpty()))
                .put("code", (error as? ListenTogetherException)?.code ?: JSONObject.NULL)
        }
        withContext(NonCancellable) { call(JSONObject().put("operation", "send").put("handle", handle).put("input", response)) }
    }

    private fun ensureOwner() {
        check(!closed.get() && owner.isActive) { "同播共享会话已关闭" }
        check(host.currentUserId() == userId) { "同播共享会话所属账号已变化" }
    }

    private suspend fun call(input: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val response = JSONObject(transport(userId, input.toString()))
        if (!response.optBoolean("ok")) throw decodeRuntimeError(response)
        response.getJSONObject("body")
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            pump?.cancel()
            if (pump == null) owner.cancel()
            mutableState.value = mutableState.value.copy(closed = true,
                listeningTime = mutableState.value.listeningTime?.update(false, nowMs()))
        }
    }
    suspend fun closeAndJoin() { close(); pump?.join() }
}

internal fun decodeRuntimeError(value: JSONObject) = ListenTogetherException(
    value.optLong("code").takeUnless { value.isNull("code") },
    value.optString("message").ifBlank { "同播共享操作失败" }, value.optJSONObject("body"),
)
internal fun decodeSessionKey(value: JSONObject) = ListenTogetherSessionKey(
    value.getLong("user_id"), value.getLong("generation"), value.getString("room_id"), value.getString("session_id"),
)
private fun decodeConfirmation(value: JSONObject) = ListenTogetherDeviceConfirmation(
    value.getLong("user_id"), value.getLong("generation"), value.getString("room_id"),
    value.getString("device_name"), value.getBoolean("taken_over"),
)
private fun decodeSessionStatus(value: JSONObject): ListenTogetherSessionStatus {
    val clock = value.optJSONObject("listening_time")
    return ListenTogetherSessionStatus(
        phase = value.getString("phase"), room = value.optJSONObject("room"), generation = value.getLong("generation"),
        roomStatus = value.getInt("room_status"), confirmation = value.optJSONObject("confirmation")?.let(::decodeConfirmation),
        issue = value.optString("issue").takeUnless { value.isNull("issue") || it.isBlank() },
        closed = value.getBoolean("closed"), transportPhase = value.getString("transport_phase"),
        listeningTime = clock?.let { ListenTogetherListeningTime(it.getLong("current_seconds"),
            it.optLong("total_seconds").takeUnless { _ -> it.isNull("total_seconds") }, it.getLong("sampled_at_ms"), it.getBoolean("running")) },
        requestPending = value.getBoolean("request_pending"),
    )
}
private fun decodeSessionNotice(value: JSONObject): ListenTogetherSessionNotice? = when (value.getString("type")) {
    "transport" -> ListenTogetherSessionNotice.Transport(value.getString("phase"))
    "device_confirmation" -> ListenTogetherSessionNotice.DeviceConfirmation(decodeConfirmation(value.getJSONObject("value")))
    "invitation_result" -> ListenTogetherSessionNotice.InvitationResult(value.getBoolean("delivered"), value.getJSONObject("body"))
    "rejected" -> ListenTogetherSessionNotice.Rejected(value.getString("reason"), value.opt("body"))
    "error" -> ListenTogetherSessionNotice.Error(value.getString("message"), value.optLong("code").takeUnless { value.isNull("code") })
    "room_status" -> ListenTogetherSessionNotice.RoomStatus(decodeSessionKey(value.getJSONObject("session")), value.getInt("status"))
    "unknown_message" -> ListenTogetherSessionNotice.UnknownMessage(value.getJSONObject("event"))
    "pat" -> ListenTogetherSessionNotice.Pat(value.getLong("target_user_id"))
    "invitation" -> ListenTogetherSessionNotice.Invitation(value.getJSONObject("body"))
    "business_notification" -> ListenTogetherSessionNotice.BusinessNotification(value.getString("topic"), value.getJSONObject("body"))
    "admission_cancellation_pending" -> ListenTogetherSessionNotice.AdmissionCancellationPending
    else -> null
}
private fun sessionJson(userId: Long, generation: Long): JSONObject = JSONObject().put("owner_id", userId).put("generation", generation)
private suspend fun <T> safeResult(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (error: CancellationException) { throw error }
catch (error: Exception) { Result.failure(error) }
