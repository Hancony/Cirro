package com.nevoit.cirro.data

import com.nevoit.cirro.backend.CirroBackend

import com.nevoit.cirro.data.model.Session
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

data class ListenTogetherInvitation(
    val userId: Long,
    val version: Long,
    val roomId: String,
    val inviterId: Long,
    val nickname: String,
    val avatarUrl: String?,
)

data class ListenTogetherInvitationState(
    val invitation: ListenTogetherInvitation? = null,
)

class ListenTogetherInvitationRepository internal constructor(
    private val backend: CirroBackend,
    private val session: StateFlow<Session>,
    private val realtime: (Long, String, Long) -> Flow<ListenTogetherRealtimeNotice> = { userId, id, generation ->
        ListenTogetherRealtime(backend, userId).events(id, generation)
    },
    private val request: suspend (Long, ListenTogetherOperation, JSONObject) -> Result<ListenTogetherResponse> =
        { userId, operation, params -> ListenTogetherApi(backend, userId).execute(operation, params) },
    private val onDiagnostic: (String) -> Unit = {},
) {
    private val mutableState = MutableStateFlow(ListenTogetherInvitationState())
    val state: StateFlow<ListenTogetherInvitationState> = mutableState.asStateFlow()
    private val observer = Mutex()
    private var ownerId: Long? = null
    private var generation = 0L
    private var lastVersion: Long? = null

    // The foreground owner cancels collection on stop; no room admission or startup request is needed.
    suspend fun observe() = observer.withLock {
        session.map { it.verifiedUserId() }.distinctUntilChanged().collectLatest { userId ->
            if (ownerId != userId) {
                ownerId = userId
                lastVersion = null
                mutableState.value = ListenTogetherInvitationState()
            }
            if (userId == null) return@collectLatest
            while (true) {
                currentCoroutineContext().ensureActive()
                val connectionGeneration = ++generation
                var unauthorized = false
                try {
                    realtime(userId, UUID.randomUUID().toString(), connectionGeneration).collect { notice ->
                        if (session.value.verifiedUserId() != userId) return@collect
                        when (notice) {
                            is ListenTogetherRealtimeNotice.State -> onDiagnostic("邀请通道：${notice.phase}")
                            is ListenTogetherRealtimeNotice.Error -> {
                                onDiagnostic("邀请通道错误：${redactRealtimeUrls(notice.message)}")
                                if (notice.code == 301L) unauthorized = true
                            }
                            is ListenTogetherRealtimeNotice.Message -> {
                                if (notice.bizType == "music_listenTogether" &&
                                    notice.serverExt.optString("subType") == "INVITATION_NOTICE"
                                ) receive(userId, notice.serverExt)
                            }
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    onDiagnostic("邀请监听失败：${redactRealtimeUrls(error.message.orEmpty())}")
                }
                if (unauthorized) return@collectLatest
                delay(5_000L)
            }
        }
    }

    private suspend fun receive(userId: Long, notification: JSONObject) {
        val data = notification.optJSONObject("data") ?: return
        val version = data.optLong("invitationVersion", -1)
        if (version <= 0 || lastVersion?.let { version <= it } == true) return
        onDiagnostic("收到邀请通知，正在读取邀请详情")
        val response = request(userId, ListenTogetherOperation.INVITATION_INFO,
            JSONObject().put("invitationVersion", version))
        currentCoroutineContext().ensureActive()
        if (session.value.verifiedUserId() != userId) return
        response.fold(
            onSuccess = { result ->
                val invitation = result.data ?: return@fold
                lastVersion = maxOf(version, invitation.optLong("invitationVersion", version))
                if (!invitation.optBoolean("display")) {
                    onDiagnostic("邀请详情无需展示")
                    return@fold
                }
                // These invitations use separate admission flows in the official client.
                if (invitation.optBoolean("hadAutoChangeMulti") ||
                    (invitation.optJSONArray("groupMembers")?.length() ?: 0) > 0 ||
                    !invitation.isNull("listeningInviteInfo") ||
                    (!invitation.isNull("joinOrpheus") && invitation.optString("joinOrpheus").isNotBlank())
                ) {
                    onDiagnostic("收到其他同播共享模式的邀请，未展示双人邀请")
                    return@fold
                }
                val roomId = invitation.optString("roomId")
                val inviterId = invitation.optLong("inviterId")
                if (roomId.isBlank() || inviterId <= 0 || inviterId == userId) {
                    onDiagnostic("邀请详情无效，未展示")
                    return@fold
                }
                mutableState.value = ListenTogetherInvitationState(ListenTogetherInvitation(
                    userId = userId,
                    version = lastVersion!!,
                    roomId = roomId,
                    inviterId = inviterId,
                    nickname = invitation.optString("nickname").ifBlank { "网易云用户" },
                    avatarUrl = invitation.optString("avatarUrl").takeIf { it.isNotBlank() },
                ))
                onDiagnostic("邀请详情已读取，等待用户处理")
            },
            onFailure = { error ->
                if (error is CancellationException) throw error
                onDiagnostic("读取邀请失败：${redactRealtimeUrls(error.message.orEmpty())}")
            },
        )
    }

    fun dismiss(invitation: ListenTogetherInvitation) {
        if (isCurrent(invitation)) {
            mutableState.value = ListenTogetherInvitationState()
        }
    }

    private fun isCurrent(invitation: ListenTogetherInvitation): Boolean =
        session.value.verifiedUserId() == invitation.userId && mutableState.value.invitation == invitation
}

private fun Session.verifiedUserId(): Long? =
    (this as? Session.LoggedIn)?.profile?.userId?.takeIf { it > 0 }
