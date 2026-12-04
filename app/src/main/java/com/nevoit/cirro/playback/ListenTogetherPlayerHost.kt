package com.nevoit.cirro.playback

import com.nevoit.cirro.backend.CirroBackend

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.ListenTogetherEligibility
import com.nevoit.cirro.data.ListenTogetherPlayerSnapshot
import com.nevoit.cirro.data.ListenTogetherSessionHost
import com.nevoit.cirro.data.ListenTogetherSessionKey
import com.nevoit.cirro.data.ListenTogetherTrialWindow
import com.nevoit.cirro.data.PlayQueueStore
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.manualNextIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@OptIn(UnstableApi::class)
internal class ListenTogetherPlayerHost(
    private val backend: CirroBackend,
    context: Context,
    private val account: AccountRepository,
    private val queue: PlayQueueStore,
    val player: Player,
    private val deviceId: String,
    private val onApply: ((() -> Unit) -> Unit),
    private val onLeave: () -> Unit,
) : ListenTogetherSessionHost {
    private val preferences = context.getSharedPreferences("listen_together", Context.MODE_PRIVATE)
    private val networks = context.getSystemService(ConnectivityManager::class.java)
    private val songs = mutableMapOf<Long, Song>()
    private val ownerId = currentUserId()
    private var key: ListenTogetherSessionKey? = null
    private val privileges = ListenTogetherPlayerPrivileges()
    var hasAudioFocus = true
    var foreground = false
    val needsTrialBoundaryCheck: Boolean get() = privileges.trialWindows.containsKey(player.currentMediaItem?.mediaId)

    override fun currentUserId() = (account.session.value as? Session.LoggedIn)?.profile?.userId
    override fun currentDeviceId() = deviceId

    override suspend fun playerSnapshot() = withContext(Dispatchers.Main.immediate) {
        val model = queue.queue.value
        val active = model.entries.getOrNull(player.currentMediaItemIndex)
        val display = model.togetherDisplayList()
        val connected = networks.getNetworkCapabilities(networks.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        ListenTogetherPlayerSnapshot(
            currentSongId = player.currentMediaItem?.mediaId,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && it >= 0 } ?: active?.song?.durationMs,
            paused = !player.playWhenReady,
            displayList = display,
            randomList = if (model.shuffle) model.entries.map { it.song.id.toString() } else emptyList(),
            playMode = model.togetherMode(),
            currentIndex = display.indexOf(player.currentMediaItem?.mediaId),
            canNetworkForPlay = connected,
            localDataSourceSongId = null,
            remotePlayIntercepted = false,
            hasAudioFocus = hasAudioFocus,
            canExecutePlayerCommands = true,
            networkConnected = connected,
            commonPlayableSongIds = privileges.playableSongIds(display),
            trialWindows = privileges.trialWindows,
            foreground = foreground,
        )
    }

    override suspend fun checkPlayerEligibility() = withContext(Dispatchers.Main.immediate) {
        ListenTogetherEligibility(!queue.queue.value.radio, "CANNOT_ENTER_WHEN_FM".takeIf { queue.queue.value.radio })
    }

    override suspend fun cacheSongDetails(session: ListenTogetherSessionKey, songs: List<JSONObject>) {
        checkOwner(session)
        val decoded = withContext(Dispatchers.Default) { backend.music.listenTogetherSongModels(songs) }
        withContext(Dispatchers.Main.immediate) {
            checkOwner(session)
            decoded.forEach { this@ListenTogetherPlayerHost.songs[it.id] = it }
        }
    }

    override suspend fun enterMode(session: ListenTogetherSessionKey, canonical: JSONObject?) {
        if (canonical != null) {
            val raw = canonical.getJSONArray("songs")
            cacheSongDetails(session, List(raw.length()) { raw.getJSONObject(it) })
        }
        withContext(Dispatchers.Main.immediate) {
            checkCurrent(session)
            if (canonical == null) return@withContext
            val playlist = canonical.getJSONObject("playlist")
            val ids = canonical.getJSONArray("songs").let { list -> List(list.length()) { list.getJSONObject(it).get("id").toString() } }
            applyQueue(
                ids, playlist.optJSONObject("randomList")?.optJSONArray("result")?.texts(),
                playlist.optString("playMode", "ORDER_LOOP"), canonical.optInt("currentIndex", 0),
                canonical.optLong("progressMs").coerceAtLeast(0), !canonical.optBoolean("playing"),
            )
        }
    }

    override suspend fun executePlayerAction(session: ListenTogetherSessionKey, action: JSONObject) =
        withContext(Dispatchers.Main.immediate) {
            checkCurrent(session)
            when (action.getString("type")) {
                "play" -> onApply { if (player.playbackState == Player.STATE_IDLE) player.prepare(); player.play() }
                "pause" -> onApply { player.pause() }
                "seek" -> onApply { player.seekTo(action.getLong("position_ms").coerceAtLeast(0)) }
                "select_song" -> onApply {
                    val index = queue.queue.value.entries.indexOfFirst { it.song.id.toString() == action.getString("song_id") }
                    check(index >= 0) { "同播共享歌曲不在当前队列" }
                    player.seekTo(index, action.optLong("position_ms").coerceAtLeast(0))
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    player.play()
                }
                "next" -> onApply {
                    val target = queue.queue.value.manualNextIndex(player.currentMediaItemIndex)
                    if (target != null) player.seekTo(target, 0) else player.pause()
                }
                "stop" -> onApply { player.pause() }
                "replace_queue" -> applyQueue(
                    action.getJSONArray("display_list").texts(), action.optJSONArray("random_list")?.texts(),
                    action.getString("play_mode"), action.optInt("position"), action.optLong("position_ms"),
                    action.optBoolean("pause_current"),
                )
                "rebuild_queue", "change_play_mode" -> {
                    val model = queue.queue.value
                    val ids = action.optJSONArray("display_list")?.texts() ?: model.togetherDisplayList()
                    val current = player.currentMediaItem?.mediaId
                    applyQueue(ids, action.optJSONArray("random_list")?.texts(), action.getString("play_mode"),
                        ids.indexOf(current).coerceAtLeast(0), player.currentPosition, !player.playWhenReady,
                        preserveCurrent = true)
                }
                "exit_room" -> onLeave()
                "neighbor_hint", "refresh_privileges" -> Unit
                else -> error("未知同播共享播放器动作")
            }
        }

    private fun applyQueue(
        ids: List<String>, random: List<String>?, mode: String, position: Int, progress: Long, paused: Boolean,
        preserveCurrent: Boolean = false,
    ) {
        val old = queue.queue.value
        old.entries.forEach { songs.putIfAbsent(it.song.id, it.song) }
        val rebuilt = togetherQueue(ids, random, mode, position, songs, old)
        val oldEntry = old.entries.getOrNull(player.currentMediaItemIndex)
        val retainedIndex = rebuilt.entries.indexOfFirst { it.uid == oldEntry?.uid }
        val updated = if (preserveCurrent && retainedIndex >= 0) rebuilt.copy(currentIndex = retainedIndex) else rebuilt
        onApply {
            val currentIndex = updated.entries.indexOfFirst { it.uid == oldEntry?.uid }
            if (preserveCurrent && currentIndex >= 0 && oldEntry != null) {
                // Keep the current media source; replacing the whole timeline would rebuffer a queue-only update.
                val before = player.currentMediaItemIndex
                if (player.mediaItemCount > before + 1) player.removeMediaItems(before + 1, player.mediaItemCount)
                if (before > 0) player.removeMediaItems(0, before)
                player.addMediaItems(0, updated.entries.take(currentIndex).map { it.song.toMediaItem(it.uid) })
                player.addMediaItems(updated.entries.drop(currentIndex + 1).map { it.song.toMediaItem(it.uid) })
            } else {
                player.setMediaItems(updated.entries.map { it.song.toMediaItem(it.uid) }, updated.currentIndex, progress.coerceAtLeast(0))
            }
            queue.set(updated)
            player.shuffleModeEnabled = false
            player.repeatMode = updated.repeatMode()
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.playWhenReady = !paused
        }
    }

    override suspend fun updateCommonPrivileges(session: ListenTogetherSessionKey, policy: JSONObject) =
        withContext(Dispatchers.Main.immediate) {
            checkCurrent(session)
            privileges.apply(policy)
        }

    override suspend fun persistRoom(session: ListenTogetherSessionKey, room: JSONObject, status: Int) =
        withContext(Dispatchers.Main.immediate) {
            checkOwner(session)
            key = session
            preferences.edit().putString("room_${session.userId}", room.toString()).putInt("status_${session.userId}", status).apply()
        }

    override suspend fun persistVersions(session: ListenTogetherSessionKey, versions: JSONArray) =
        withContext(Dispatchers.Main.immediate) {
            checkCurrent(session)
            preferences.edit().putString("versions_${session.userId}", versions.toString()).apply()
        }

    override suspend fun clearRoomState(session: ListenTogetherSessionKey) {
        if (key != null && key != session) return
        preferences.edit().remove("room_${session.userId}").remove("status_${session.userId}")
            .remove("versions_${session.userId}").apply()
    }

    override suspend fun exitMode(session: ListenTogetherSessionKey) = withContext(Dispatchers.Main.immediate) {
        if (key != session) return@withContext
        key = null
        privileges.clear()
    }

    private fun checkOwner(session: ListenTogetherSessionKey) {
        check(session.userId == ownerId && currentUserId() == ownerId) { "同播共享账号已变化" }
    }

    private fun checkCurrent(session: ListenTogetherSessionKey) {
        checkOwner(session)
        check(key == session) { "同播共享会话已变化" }
    }
}

internal class ListenTogetherPlayerPrivileges {
    private var hasPolicy = false
    private val unplayable = mutableSetOf<String>()
    var trialWindows: Map<String, ListenTogetherTrialWindow> = emptyMap()
        private set

    fun playableSongIds(displayList: List<String>): List<String>? =
        if (hasPolicy) displayList.filterNot(unplayable::contains) else null

    fun apply(policy: JSONObject) {
        val playable = policy.optJSONArray("common_playable_song_ids")?.texts()?.toSet()
        val covered = policy.getJSONObject("songs").keys().asSequence().toSet()
        // A queue replacement introduces unknown songs; the old whitelist cannot deny them.
        // Keep explicit denials cached by song until native policy updates them or the session ends.
        for (id in covered) {
            if (playable == null || id in playable) unplayable.remove(id) else unplayable.add(id)
        }
        trialWindows = buildMap {
            putAll(trialWindows)
            covered.forEach(::remove)
            val windows = policy.optJSONObject("trial_windows")
            if (windows != null) for (id in windows.keys()) {
                val window = windows.getJSONObject(id)
                put(id, ListenTogetherTrialWindow(window.getLong("start_ms"), window.getLong("end_ms")))
            }
        }
        hasPolicy = true
    }

    fun clear() {
        hasPolicy = false
        unplayable.clear()
        trialWindows = emptyMap()
    }
}

private fun JSONArray.texts(): List<String> = List(length()) { get(it).toString() }
