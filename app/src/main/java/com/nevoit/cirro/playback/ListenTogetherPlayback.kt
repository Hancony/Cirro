package com.nevoit.cirro.playback

import com.nevoit.cirro.backend.CirroBackend

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.ListenTogetherDeviceDecision
import com.nevoit.cirro.data.ListenTogetherInvitation
import com.nevoit.cirro.data.ListenTogetherException
import com.nevoit.cirro.data.ListenTogetherFriend
import com.nevoit.cirro.data.ListenTogetherLog
import com.nevoit.cirro.data.ListenTogetherRoomUser
import com.nevoit.cirro.data.ListenTogetherSession
import com.nevoit.cirro.data.ListenTogetherSessionNotice
import com.nevoit.cirro.data.ListenTogetherRealtimeRouter
import com.nevoit.cirro.data.PlayQueueStore
import com.nevoit.cirro.data.redactRealtimeUrls
import com.nevoit.cirro.data.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.json.JSONObject

@OptIn(UnstableApi::class)
class ListenTogetherPlayback internal constructor(
    private val backend: CirroBackend,
    private val context: Context,
    private val account: AccountRepository,
    private val queue: PlayQueueStore,
    private val applicationScope: CoroutineScope,
    private val realtime: ListenTogetherRealtimeRouter,
    private val log: ListenTogetherLog,
) {
    private data class PlayerOwner(val player: Player, val scope: CoroutineScope)
    private val owners = MutableStateFlow<PlayerOwner?>(null)
    private val mutableSession = MutableStateFlow<ListenTogetherPlaybackSession?>(null)
    internal val session = mutableSession.asStateFlow()
    private val mutableJoining = MutableStateFlow(false)
    val joining = mutableJoining.asStateFlow()
    private val mutableInviteFriendsVisible = MutableStateFlow(false)
    val inviteFriendsVisible = mutableInviteFriendsVisible.asStateFlow()
    private val mutableInvitingFriend = MutableStateFlow<Long?>(null)
    val invitingFriend = mutableInvitingFriend.asStateFlow()
    private val mutableMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = mutableMessages.asSharedFlow()
    private var monitor: Job? = null
    private var accountMonitor: Job? = null
    private var bindingScope: CoroutineScope? = null
    private var host: ListenTogetherPlayerHost? = null
    private var applying = false
    private var pendingAdmission: CompletableDeferred<Result<Unit>>? = null
    private var pendingInvitation: CompletableDeferred<Result<Unit>>? = null
    private var outgoingInvitation: ListenTogetherPlaybackSession? = null
    private var restoreObserver: Job? = null
    private var restoration: Job? = null
    private var readyOwner: PlayerOwner? = null
    private var foreground = false

    fun accept(invitation: ListenTogetherInvitation, onJoined: () -> Unit) {
        applicationScope.launch(Dispatchers.Main.immediate) {
            join(invitation).fold(onSuccess = { onJoined() }, onFailure = {
                logFailure("join", it)
                showBriefMessage(it.message ?: "加入同播共享失败")
            })
        }
    }

    fun showInviteFriends() { mutableInviteFriendsVisible.value = true }

    fun hideInviteFriends() { mutableInviteFriendsVisible.value = false }

    fun invite(userId: Long, friend: ListenTogetherFriend, onResult: (Result<Unit>) -> Unit) {
        applicationScope.launch(Dispatchers.Main.immediate, start = CoroutineStart.UNDISPATCHED) {
            if (mutableInvitingFriend.value != null || mutableJoining.value) return@launch
            mutableInvitingFriend.value = friend.userId
            val result = try {
                check((account.session.value as? Session.LoggedIn)?.profile?.userId == userId) { "登录账号已变化" }
                check(friend.canInvite && friend.userId > 0 && friend.userId != userId) { "无法邀请这位好友" }
                restoration?.cancelAndJoin()
                val existing = session.value
                if (existing != null && existing === outgoingInvitation &&
                    existing.session.state.value.phase == "waiting" && !existing.session.state.value.requestPending) {
                    // A failed delivery may leave our waiting room alive; finish it before a new attempt.
                    leave().getOrThrow()
                }
                enter(userId, null, ListenTogetherRoomUser(friend.userId, friend.nickname, friend.avatarUrl, null))
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { Result.failure(error) }
            finally { mutableInvitingFriend.value = null }
            result.onFailure { logFailure("invite", it) }
            if (result.isSuccess) showBriefMessage("邀请已发送")
            onResult(result)
        }
    }

    fun attach(player: Player, scope: CoroutineScope): AutoCloseable {
        val owner = PlayerOwner(player, scope)
        owners.value = owner
        player.addListener(listener)
        return AutoCloseable {
            player.removeListener(listener)
            if (owners.value === owner) {
                restoreObserver?.cancel()
                restoreObserver = null
                restoration?.cancel()
                restoration = null
                readyOwner = null
                owners.value = null
                release()
            }
        }
    }

    fun playerReady() {
        val owner = owners.value ?: return
        readyOwner = owner
        if (restoreObserver?.isActive == true) return
        restoreObserver = owner.scope.launch {
            account.session.map { (it as? Session.LoggedIn)?.profile?.userId }.distinctUntilChanged()
                .collectLatest { userId ->
                    restoration?.cancelAndJoin()
                    if (userId != null) launchRestoration(owner, userId)?.join()
                }
        }
    }

    fun appForegrounded() {
        foreground = true
        host?.foreground = true
        if (session.value?.session?.state?.value?.roomStatus in 1..2) {
            dispatch { it.foregroundResumed() }
            return
        }
        val owner = owners.value?.takeIf { it === readyOwner } ?: return
        val userId = (account.session.value as? Session.LoggedIn)?.profile?.userId ?: return
        launchRestoration(owner, userId)
    }

    fun appBackgrounded() {
        foreground = false
        host?.foreground = false
    }

    private fun launchRestoration(owner: PlayerOwner, userId: Long): Job? {
        if (session.value != null || mutableJoining.value || restoration?.isActive == true) return null
        val job = owner.scope.launch(start = CoroutineStart.LAZY) {
            try {
                enter(userId, null).onFailure { logFailure("restore", it) }
            } finally {
                if (restoration === currentCoroutineContext()[Job]) restoration = null
            }
        }
        restoration = job
        job.start()
        return job
    }

    suspend fun join(invitation: ListenTogetherInvitation): Result<Unit> = withContext(Dispatchers.Main.immediate) {
        restoration?.cancelAndJoin()
        enter(invitation.userId, invitation)
    }

    private suspend fun enter(
        userId: Long,
        invitation: ListenTogetherInvitation?,
        invitee: ListenTogetherRoomUser? = null,
    ): Result<Unit> = withContext(Dispatchers.Main.immediate) {
        if (mutableJoining.value) return@withContext Result.failure(IllegalStateException("正在加入同播共享"))
        if ((account.session.value as? Session.LoggedIn)?.profile?.userId != userId) {
            return@withContext Result.failure(IllegalStateException("登录账号已变化"))
        }
        session.value?.let {
            if (!it.session.state.value.closed && it.session.state.value.roomStatus != 0) {
                return@withContext if (invitee == null && (invitation == null || it.session.state.value.room?.optString("roomId") == invitation.roomId)) Result.success(Unit)
                else Result.failure(IllegalStateException("请先结束当前同播共享"))
            }
        }
        if (invitation != null || invitee != null) mutableJoining.value = true
        var candidate: ListenTogetherPlaybackSession? = null
        try {
            val owner = owners.value ?: return@withContext Result.failure(IllegalStateException("播放器正在连接，请稍后重试"))
            check(!queue.queue.value.radio) { "请先退出电台再加入同播共享" }
            release()
            val lifetime = CoroutineScope(owner.scope.coroutineContext + SupervisorJob(owner.scope.coroutineContext[Job]))
            bindingScope = lifetime
            val deviceId = withContext(Dispatchers.IO) { backend.music.listenTogetherDeviceId(userId) }
            check(owners.value === owner) { "播放器已断开，请重试" }
            check((account.session.value as? Session.LoggedIn)?.profile?.userId == userId) { "登录账号已变化" }
            val playerHost = ListenTogetherPlayerHost(backend, context, account, queue, owner.player, deviceId,
                onApply = { action -> applying = true; try { action() } finally { applying = false } },
                onLeave = { lifetime.launch { leave() } })
            playerHost.hasAudioFocus = owner.player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
            playerHost.foreground = foreground
            host = playerHost
            val together = ListenTogetherSession(backend, userId, playerHost, lifetime,
                onDiagnostic = { log.debug("ListenTogetherSync", it) })
            val binding = ListenTogetherPlaybackSession(together,
                invitee ?: invitation?.let { ListenTogetherRoomUser(it.inviterId, it.nickname, it.avatarUrl.orEmpty(), null) })
            candidate = binding
            mutableSession.value = binding
            if (invitee != null) outgoingInvitation = binding
            val admitted = CompletableDeferred<Result<Unit>>()
            pendingAdmission = admitted
            val delivered = if (invitee != null) CompletableDeferred<Result<Unit>>() else null
            pendingInvitation = delivered
            monitor = lifetime.launch(start = CoroutineStart.UNDISPATCHED) {
                together.notices.collect { notice ->
                    when (notice) {
                        is ListenTogetherSessionNotice.Rejected -> {
                            val message = (notice.body as? JSONObject)?.optString("message")?.takeIf { it.isNotBlank() }
                                ?: when (notice.reason) {
                                    "ALREADY_IN_ROOM" -> "已在其他同播房间，请先退出后重试"
                                    "PLAYLIST_EMPTY", "PLAYLIST_DETAIL_EMPTY" -> "对方的播放队列暂时不可用"
                                    "END_NOT_CONFIRMED", "END_UNAVAILABLE" -> "退出同播共享未成功，请重试"
                                    else -> "加入同播共享失败，请重试"
                                }
                            val failure = Result.failure<Unit>(IllegalStateException(message))
                            delivered?.complete(failure)
                            if (!admitted.complete(failure) && delivered == null) showBriefMessage(message)
                            log.warn("ListenTogetherSync", "rejected reason=${notice.reason} message=${redactRealtimeUrls(message)}")
                        }
                        is ListenTogetherSessionNotice.Error -> {
                            if (together.state.value.roomStatus != 0 ||
                                !admitted.complete(Result.failure(IllegalStateException(notice.message)))) {
                                showBriefMessage(notice.message)
                            }
                            if (together.state.value.roomStatus == 0 || notice.code == 301L) {
                                delivered?.complete(Result.failure(IllegalStateException(notice.message)))
                            }
                            logFailure("session", ListenTogetherException(notice.code, notice.message, null))
                        }
                        is ListenTogetherSessionNotice.InvitationResult -> {
                            val result = if (notice.delivered) Result.success(Unit) else Result.failure(
                                IllegalStateException((notice.body.optJSONObject("data") ?: notice.body).optString("message")
                                    .takeIf { it.isNotBlank() } ?: "邀请未发送，请重试"))
                            delivered?.complete(result)
                        }
                        else -> Unit
                    }
                }
            }
            lifetime.launch {
                var foregroundGeneration: Long? = null
                together.state.collect { state ->
                    if (state.roomStatus in 1..2 && state.phase in setOf("waiting", "connected")) admitted.complete(Result.success(Unit))
                    if (foreground && state.roomStatus in 1..2 && foregroundGeneration != state.generation) {
                        foregroundGeneration = state.generation
                        together.foregroundResumed()
                    }
                    if (invitation == null && invitee == null && state.generation > 0 && !state.requestPending &&
                        state.phase in setOf("idle", "device_confirmation")) admitted.complete(Result.success(Unit))
                    if (state.closed || (admitted.isCompleted && state.phase == "idle" && state.roomStatus == 0)) {
                        if (mutableSession.value === binding) {
                            admitted.complete(Result.failure(IllegalStateException(state.issue ?: "同播共享已结束")))
                            release()
                        }
                    }
                }
            }
            accountMonitor = lifetime.launch {
                account.session.collect { state ->
                    val current = (state as? Session.LoggedIn)?.profile?.userId
                    if (state != Session.Unknown && current != userId && mutableSession.value === binding) {
                        admitted.complete(Result.failure(IllegalStateException("登录账号已变化")))
                        release()
                    }
                }
            }
            lifetime.launch {
                while (isActive) {
                    delay(1_000)
                    if (together.state.value.roomStatus == 2 && playerHost.needsTrialBoundaryCheck) together.checkTrialBoundary()
                }
            }
            when {
                invitee != null -> together.createInvite("songplay_more", inviteeId = invitee.userId).getOrThrow()
                invitation != null -> together.accept(invitation.roomId, invitation.inviterId).getOrThrow()
                else -> together.restore(deviceId).getOrThrow()
            }
            val admission = admitted.await()
            val result = if (admission.isSuccess && delivered != null) delivered.await() else admission
            if (pendingAdmission === admitted) pendingAdmission = null
            if (pendingInvitation === delivered) pendingInvitation = null
            if (result.isFailure && together.state.value.room == null) release()
            result
        } catch (error: CancellationException) {
            if (candidate != null && session.value === candidate && candidate.session.state.value.roomStatus == 0) release()
            throw error
        } catch (error: Exception) {
            if (session.value?.session?.state?.value?.room == null) release()
            Result.failure(error)
        } finally {
            mutableJoining.value = false
        }
    }

    suspend fun leave(): Result<Unit> {
        val active = session.value?.session ?: return Result.success(Unit)
        return try {
            active.leave("").getOrThrow()
            val finished = active.state.first { it.phase != "ending" || it.closed }
            if (finished.phase != "idle" && !finished.closed) error(finished.issue ?: "退出同播共享未成功")
            Result.success(Unit)
        } catch (error: CancellationException) { throw error }
        catch (error: Exception) {
            logFailure("leave", error)
            showBriefMessage(error.message ?: "退出同播共享失败")
            Result.failure(error)
        }
    }

    fun playModeChanged() = dispatch { it.localPlaylist(JSONObject().put("type", "change_play_mode")) }

    suspend fun decideDevice(decision: ListenTogetherDeviceDecision) {
        val active = session.value?.session ?: return
        val confirmation = active.state.value.confirmation ?: return
        active.decideDevice(confirmation, decision).onFailure {
            logFailure("device decision", it)
            showBriefMessage(it.message ?: "设备切换失败")
        }
    }

    private fun release() {
        pendingAdmission?.complete(Result.failure(IllegalStateException("同播共享会话已关闭")))
        pendingAdmission = null
        pendingInvitation?.complete(Result.failure(IllegalStateException("同播共享会话已关闭")))
        pendingInvitation = null
        outgoingInvitation = null
        val old = mutableSession.value
        mutableSession.value = null
        old?.session?.close()
        monitor?.cancel()
        monitor = null
        accountMonitor?.cancel()
        accountMonitor = null
        bindingScope?.cancel()
        bindingScope = null
        host = null
    }

    private fun dispatch(allowWhileApplying: Boolean = false, block: suspend (ListenTogetherSession) -> Result<Unit>) {
        if (applying && !allowWhileApplying) return
        val active = session.value?.session ?: return
        val scope = bindingScope ?: return
        scope.launch {
            yield()
            if (session.value?.session !== active || active.state.value.roomStatus !in 1..2) return@launch
            block(active).onFailure {
                logFailure("sync", it)
                showBriefMessage(it.message ?: "同播共享同步失败")
            }
        }
    }

    private fun showBriefMessage(message: String) {
        listenTogetherToastMessage(message)?.let { mutableMessages.tryEmit(redactRealtimeUrls(it)) }
    }

    private fun logFailure(operation: String, error: Throwable) {
        if (error is CancellationException) throw error
        log.warn("ListenTogetherSync", "$operation failed code=${(error as? ListenTogetherException)?.code} " +
            "error=${error.javaClass.simpleName} message=${redactRealtimeUrls(error.message.orEmpty())}")
    }

    private fun audioFocusChanged(focused: Boolean) {
        val current = host ?: return
        if (current.hasAudioFocus == focused) return
        log.debug("ListenTogetherSync", "player focus=$focused")
        current.hasAudioFocus = focused
        dispatch(allowWhileApplying = true) { if (focused) it.dispatchAfterFocusChange() else it.audioFocusLost() }
    }

    private val listener = object : Player.Listener {
        private var previousSong: String? = null

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                audioFocusChanged(false)
            } else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                // Pausing does not reacquire focus. Media3 can also reject a play request while suppressed.
                if (playWhenReady) audioFocusChanged(
                    owners.value?.player?.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE)
                dispatch { it.localPlayback(if (playWhenReady) "PLAY" else "PAUSE") }
            }
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            audioFocusChanged(playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE)
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason != Player.DISCONTINUITY_REASON_SEEK) return
            val former = oldPosition.mediaItem?.mediaId
            val changed = former != newPosition.mediaItem?.mediaId
            dispatch { it.localPlayback(if (changed) "GOTO" else "PROGRESS", former, newPosition.positionMs) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val former = previousSong
            previousSong = mediaItem?.mediaId
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                dispatch { it.localPlayback("GOTO", former, 0, automatic = true) }
            }
            if (mediaItem != null) dispatch { it.musicStarted() }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) dispatch { it.replaceQueue() }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            dispatch { it.localPlaylist(JSONObject().put("type", "change_play_mode")) }
        }
    }
}

internal fun listenTogetherToastMessage(message: String): String? = message.trim().replace("一起听", "同播共享").takeIf {
    it.isNotEmpty() && it.length <= 40 && '\n' !in it && '\r' !in it
}
