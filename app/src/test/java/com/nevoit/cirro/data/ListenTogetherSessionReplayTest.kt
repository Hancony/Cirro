package com.nevoit.cirro.data

import com.nevoit.cirro.playback.ListenTogetherPlayerPrivileges
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTogetherSessionReplayTest {
    @Test
    fun waiting_invitation_checks_members_instead_of_requesting_peer_playback() = runBlocking {
        withTimeout(10_000) {
            run {
                val host = ReplayHost().apply { foreground = true }
                val incoming = Channel<ListenTogetherRealtimeNotice>(Channel.UNLIMITED)
                val inviting = CompletableDeferred<Unit>()
                val releaseInvite = CompletableDeferred<Unit>()
                val calls = CopyOnWriteArrayList<ListenTogetherOperation>()
                val failures = Channel<ListenTogetherSessionNotice.Error>(Channel.UNLIMITED)
                val syncNotices = Channel<Unit>(Channel.UNLIMITED)
                var peerJoined = false
                val session = replaySession(7, host, this,
                    request = { operation, _ ->
                        calls += operation
                        if (!peerJoined && operation in setOf(ListenTogetherOperation.SYNC_NOTICE, ListenTogetherOperation.SYNC_PLAYLIST_GET)) {
                            Result.failure(ListenTogetherException(488, "一起听已失效，可邀请好友进入新的一起听。", null))
                        } else Result.success(when (operation) {
                            ListenTogetherOperation.ROOM_CREATE -> reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room()))
                            ListenTogetherOperation.INVITE -> {
                                inviting.complete(Unit)
                                releaseInvite.await()
                                reply(JSONObject().put("result", true))
                            }
                            ListenTogetherOperation.STATUS -> reply(JSONObject().put("inRoom", true).put("status", "WAITING").put("roomInfo", room()))
                            ListenTogetherOperation.PRIVILEGE_GET -> reply(JSONObject().put("result", JSONArray()
                                .put(JSONObject().put("songId", "1").put("playable", true))
                                .put(JSONObject().put("songId", "2").put("playable", true))))
                            ListenTogetherOperation.RELATION_STATISTICS -> reply(JSONObject().put("currentConnectionTime", 0))
                            ListenTogetherOperation.SYNC_NOTICE -> { syncNotices.send(Unit); reply(JSONObject().put("result", true)) }
                            ListenTogetherOperation.PLAY_COMMAND, ListenTogetherOperation.SYNC_LIST_COMMAND -> reply(JSONObject().put("result", true))
                            else -> error("Unexpected waiting invite request: $operation")
                        })
                    },
                    songDetails = { error("A waiting invitation must retain the local queue") },
                    realtime = { _, _ -> flow { for (notice in incoming) emit(notice) } },
                    nowMs = { 0 },
                )
                val collector = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                    session.notices.collect { if (it is ListenTogetherSessionNotice.Error) failures.send(it) }
                }
                try {
                    session.createInvite("songplay_more", 8).getOrThrow()
                    inviting.await()
                    session.foregroundResumed().getOrThrow()
                    session.networkReconnected().getOrThrow()
                    repeat(3) { yield() }
                    assertFalse("Waiting for an invitee requested peer playback", calls.contains(ListenTogetherOperation.SYNC_NOTICE))
                    assertFalse(calls.contains(ListenTogetherOperation.SYNC_PLAYLIST_GET))
                    assertFalse(calls.contains(ListenTogetherOperation.STATUS))
                    releaseInvite.complete(Unit)
                    session.state.first { it.phase == "waiting" && !it.requestPending }
                    session.foregroundResumed().getOrThrow()
                    session.networkReconnected().getOrThrow()
                    session.audioFocusLost().getOrThrow()
                    session.dispatchAfterFocusChange().getOrThrow()
                    repeat(3) { yield() }
                    assertTrue(calls.contains(ListenTogetherOperation.STATUS))
                    assertFalse(calls.contains(ListenTogetherOperation.SYNC_NOTICE))
                    assertFalse(calls.contains(ListenTogetherOperation.SYNC_PLAYLIST_GET))
                    assertTrue(failures.tryReceive().isFailure)
                    assertEquals("waiting", session.state.value.phase)
                    assertEquals(listOf("1", "2"), host.queue)
                    assertEquals(0, host.exits)

                    peerJoined = true
                    incoming.send(joined())
                    session.state.first { it.phase == "connected" && it.listeningTime != null }
                    host.policies.receive()
                    session.foregroundResumed().getOrThrow()
                    syncNotices.receive()
                    assertTrue(failures.tryReceive().isFailure)
                } finally { releaseInvite.complete(Unit); session.closeAndJoin(); collector.cancel() }
            }
        }
    }

    @Test
    fun outgoing_invites_use_created_room_type_and_wait_for_actual_delivery_then_allow_cleanup() = runBlocking {
        for (outcome in listOf("delivered", "rejected", "network_failure")) withTimeout(10_000) {
            run {
                val host = ReplayHost()
                val sending = CompletableDeferred<JSONObject>()
                val releaseInvite = CompletableDeferred<Unit>()
                val deliveries = Channel<ListenTogetherSessionNotice.InvitationResult>(Channel.UNLIMITED)
                val session = replaySession(7, host, this,
                    request = { operation, params ->
                        when (operation) {
                            ListenTogetherOperation.ROOM_CREATE -> {
                                assertEquals("8", params.getString("inviteUid"))
                                assertEquals("songplay_more", params.getString("refer"))
                                Result.success(reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room().put("ltType", 17))))
                            }
                            ListenTogetherOperation.INVITE -> {
                                sending.complete(params)
                                releaseInvite.await()
                                if (outcome == "network_failure") Result.failure(ListenTogetherException(503, "暂时不可用", null))
                                else Result.success(reply(JSONObject().put("result", outcome == "delivered")))
                            }
                            ListenTogetherOperation.END -> Result.success(reply(JSONObject().put("success", true)))
                            else -> error("Unexpected outgoing invite IO: $operation")
                        }
                    },
                    songDetails = { error("Creating an invitation must retain the local queue") },
                    realtime = { _, _ -> flow { kotlinx.coroutines.awaitCancellation() } },
                    nowMs = { 0 },
                )
                val collector = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                    session.notices.collect { if (it is ListenTogetherSessionNotice.InvitationResult) deliveries.send(it) }
                }
                try {
                    session.createInvite("songplay_more", 8).getOrThrow()
                    val request = sending.await()
                    assertEquals("room", request.getString("roomId"))
                    assertEquals("8", request.getString("acceptorId"))
                    assertEquals(17, request.getInt("ltType"))
                    val waiting = session.state.first { it.phase == "waiting" }
                    assertTrue(waiting.requestPending)
                    assertEquals(listOf("1", "2"), host.queue)
                    assertTrue(deliveries.tryReceive().isFailure)
                    releaseInvite.complete(Unit)
                    assertEquals(outcome == "delivered", deliveries.receive().delivered)
                    session.state.first { !it.requestPending }
                    assertEquals("waiting", session.state.value.phase)
                    session.leave("").getOrThrow()
                    session.state.first { it.phase == "idle" }
                    assertEquals(1, host.exits)
                } finally { releaseInvite.complete(Unit); session.closeAndJoin(); collector.cancel() }
            }
        }
    }

    @Test
    fun replacing_the_entire_queue_keeps_playing_while_new_common_privileges_are_pending() = runBlocking {
        for (replacementPlayable in listOf(true, false)) withTimeout(10_000) {
            run {
                val host = ReplayHost()
                val refreshStarted = CompletableDeferred<Unit>()
                val releaseRefresh = CompletableDeferred<Unit>()
                val reports = Channel<JSONObject>(Channel.UNLIMITED)
                var privilegeRequests = 0
                val session = replaySession(7, host, this,
                    request = { operation, params -> Result.success(when (operation) {
                        ListenTogetherOperation.ACCEPT -> reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room()
                            .put("creatorId", 8).put("roomUsers", JSONArray().put(JSONObject().put("userId", 7))
                                .put(JSONObject().put("userId", 8)))))
                        ListenTogetherOperation.SYNC_PLAYLIST_GET -> reply(JSONObject()
                            .put("playlist", JSONObject().put("replace", true).put("playMode", "ORDER_LOOP").put("version", JSONArray())
                                .put("displayList", JSONObject().put("changed", true).put("result", JSONArray().put("1").put("2")))
                                .put("randomList", JSONObject().put("changed", false).put("result", JSONArray())))
                            .put("playCommand", JSONObject().put("targetSongId", "1").put("commandType", "PLAY")
                                .put("progress", 0).put("playStatus", "PLAY")))
                        ListenTogetherOperation.PRIVILEGE_GET -> {
                            val ids = if (++privilegeRequests == 1) listOf(1, 2) else {
                                refreshStarted.complete(Unit)
                                releaseRefresh.await()
                                listOf(3, 4)
                            }
                            reply(JSONObject().put("result", JSONArray(ids.map {
                                JSONObject().put("songId", it).put("playable", privilegeRequests == 1 || replacementPlayable)
                            })))
                        }
                        ListenTogetherOperation.RELATION_STATISTICS -> reply(JSONObject().put("currentConnectionTime", 1))
                        ListenTogetherOperation.SYNC_LIST_COMMAND -> {
                            reports.send(params.getJSONObject("playlistParam")); reply(JSONObject())
                        }
                        ListenTogetherOperation.PLAY_COMMAND -> {
                            reports.send(params.getJSONObject("commandInfo")); reply(JSONObject())
                        }
                        else -> error("Unexpected queue replacement IO: $operation")
                    }) },
                    songDetails = { Result.success(ListenTogetherResponse(JSONObject().put("code", 200)
                        .put("songs", JSONArray().put(JSONObject().put("id", 1)).put(JSONObject().put("id", 2))))) },
                    realtime = { _, _ -> flow { kotlinx.coroutines.awaitCancellation() } },
                    config = JSONObject().put("playback_debounce_ms", 0),
                    nowMs = { System.nanoTime() / 1_000_000 },
                )
                try {
                    session.accept("room", 8).getOrThrow()
                    host.policies.receive()
                    host.queue = listOf("3", "4")
                    host.currentSong = "3"
                    session.replaceQueue().getOrThrow()
                    refreshStarted.await()
                    assertTrue("Old queue privileges stopped a new queue before its permissions returned", host.actions.tryReceive().isFailure)
                    assertEquals("REPLACE", reports.receive().getString("commandType"))
                    val play = reports.receive()
                    assertEquals("PLAY", play.getString("commandType"))
                    assertEquals("3", play.getString("targetSongId"))
                    releaseRefresh.complete(Unit)
                    host.policies.receive()
                    session.checkTrialBoundary().getOrThrow()
                    if (replacementPlayable) assertTrue(host.actions.tryReceive().isFailure)
                    else assertEquals("stop", host.actions.receive().getString("type"))
                } finally { releaseRefresh.complete(Unit); session.closeAndJoin() }
            }
        }
    }

    @Test
    fun failed_reports_retry_without_taps_but_never_replay_superseded_playback() = runBlocking {
        for (scenario in listOf("retry", "local_pause", "remote_pause", "remote_noop", "exhausted", "unauthorized")) withTimeout(15_000) {
            run {
                val host = ReplayHost().apply { foreground = true }
                val incoming = Channel<ListenTogetherRealtimeNotice>(Channel.UNLIMITED)
                val uploads = Channel<JSONObject>(Channel.UNLIMITED)
                val errors = Channel<ListenTogetherSessionNotice.Error>(Channel.UNLIMITED)
                val syncNotices = Channel<Unit>(Channel.UNLIMITED)
                val remoteProcessed = Channel<Unit>(Channel.UNLIMITED)
                val releaseFirst = CompletableDeferred<Unit>()
                var attempts = 0
                val session = replaySession(7, host, this,
                    request = { operation, params ->
                        if (operation == ListenTogetherOperation.PLAY_COMMAND) {
                            attempts++
                            uploads.send(JSONObject(params.getJSONObject("commandInfo").toString()))
                            when {
                                scenario == "unauthorized" -> Result.failure(ListenTogetherException(301, "登录失效", null))
                                scenario in listOf("local_pause", "remote_pause", "remote_noop") && attempts == 1 -> {
                                    releaseFirst.await()
                                    Result.failure(java.io.IOException("connection lost"))
                                }
                                scenario == "exhausted" && attempts <= 4 -> Result.failure(java.io.IOException("connection lost"))
                                scenario == "retry" && attempts == 1 -> Result.failure(java.io.IOException("connection lost"))
                                scenario == "retry" && attempts == 2 -> Result.success(reply(JSONObject().put("result", false)))
                                else -> Result.success(reply(JSONObject().put("result", true)))
                            }
                        } else Result.success(when (operation) {
                            ListenTogetherOperation.ACCEPT -> reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room()
                                .put("creatorId", 8).put("roomUsers", JSONArray().put(JSONObject().put("userId", 7))
                                    .put(JSONObject().put("userId", 8)))))
                            ListenTogetherOperation.SYNC_PLAYLIST_GET -> reply(JSONObject()
                                .put("playlist", JSONObject().put("replace", true).put("playMode", "ORDER_LOOP").put("version", JSONArray())
                                    .put("displayList", JSONObject().put("changed", true).put("result", JSONArray().put("1").put("2")))
                                    .put("randomList", JSONObject().put("changed", false).put("result", JSONArray())))
                                .put("playCommand", JSONObject().put("targetSongId", "1").put("commandType", "PLAY")
                                    .put("progress", 0).put("playStatus", "PLAY")))
                            ListenTogetherOperation.PRIVILEGE_GET -> reply(JSONObject().put("result", JSONArray()
                                .put(JSONObject().put("songId", "1").put("playable", true))
                                .put(JSONObject().put("songId", "2").put("playable", true))))
                            ListenTogetherOperation.RELATION_STATISTICS -> reply(JSONObject().put("currentConnectionTime", 1))
                            ListenTogetherOperation.SYNC_NOTICE -> { syncNotices.send(Unit); reply(JSONObject().put("result", true)) }
                            else -> error("Unexpected report replay IO: $operation")
                        })
                    },
                    songDetails = { Result.success(ListenTogetherResponse(JSONObject().put("code", 200)
                        .put("songs", JSONArray().put(JSONObject().put("id", 1)).put(JSONObject().put("id", 2))))) },
                    realtime = { _, _ -> flow {
                        emit(ListenTogetherRealtimeNotice.State("connected"))
                        for (notice in incoming) emit(notice)
                    } },
                    config = JSONObject().put("playback_debounce_ms", 0),
                    nowMs = { System.nanoTime() / 1_000_000 },
                    onDiagnostic = { if (it.startsWith("sync input=remote_event")) remoteProcessed.trySend(Unit) },
                )
                val collector = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                    session.notices.collect { if (it is ListenTogetherSessionNotice.Error) errors.send(it) }
                }
                try {
                    session.accept("room", 8).getOrThrow()
                    session.state.first { it.listeningTime != null }
                    session.localPlayback("PLAY").getOrThrow()
                    val first = uploads.receive()
                    assertEquals("PLAY", first.getString("commandType"))
                    when (scenario) {
                        "retry" -> repeat(2) {
                            assertEquals(first.toString(), uploads.receive().toString())
                        }
                        "exhausted" -> {
                            repeat(3) { assertEquals(first.toString(), uploads.receive().toString()) }
                            errors.receive()
                            host.positionMs = 12_000
                        }
                        "local_pause" -> {
                            host.paused = true
                            session.localPlayback("PAUSE").getOrThrow()
                            releaseFirst.complete(Unit)
                            assertEquals("PAUSE", uploads.receive().getString("commandType"))
                        }
                        "remote_pause", "remote_noop" -> {
                            if (scenario == "remote_noop") host.paused = true
                            val extension = JSONObject().put("serverExt", JSONObject().put("type", 20000)
                                .put("content", JSONObject().put("roomId", "room").put("serverSeq", 4).put("sendUid", 8)
                                    .put("targetSongId", "1").put("commandType", "PAUSE").put("progress", 0).put("playStatus", "PAUSE")).toString())
                            incoming.send(ListenTogetherRealtimeNotice.Message("chatroom_msg_im_notice_new", JSONObject()
                                .put("bizType", "listen_together").put("content", JSONObject().put("ext", extension.toString()).toString())))
                            remoteProcessed.receive()
                            if (scenario == "remote_pause") {
                                assertEquals("pause", host.actions.receive().getString("type"))
                                host.paused = true
                            } else assertTrue(host.actions.tryReceive().isFailure)
                            releaseFirst.complete(Unit)
                        }
                        "unauthorized" -> {
                            assertEquals(301L, errors.receive().code)
                            session.state.first { it.phase == "idle" }
                        }
                    }
                    if (scenario != "unauthorized") {
                        session.foregroundResumed().getOrThrow()
                        syncNotices.receive()
                    }
                    if (scenario == "exhausted") {
                        val recovered = uploads.receive()
                        assertTrue(recovered.getInt("clientSeq") > first.getInt("clientSeq"))
                        assertEquals(12_000, recovered.getInt("progress"))
                    }
                    assertTrue("$scenario emitted an extra playback report", uploads.tryReceive().isFailure)
                    assertTrue("$scenario emitted a premature or duplicate error", errors.tryReceive().isFailure)
                } finally { releaseFirst.complete(Unit); session.closeAndJoin(); collector.cancel() }
            }
        }
    }

    @Test
    fun real_rust_accepts_and_restores_canonical_playback_and_ends_the_room() = runBlocking {
        for (restoring in listOf(false, true)) withTimeout(20_000) {
            run {
                val host = ReplayHost()
                val calls = CopyOnWriteArrayList<ListenTogetherOperation>()
                val incoming = Channel<ListenTogetherRealtimeNotice>(Channel.UNLIMITED)
                val pats = Channel<Long>(Channel.UNLIMITED)
                val session = replaySession(7, host, this,
                    request = { operation, params ->
                        calls += operation
                        Result.success(when (operation) {
                            ListenTogetherOperation.RECONNECT_INFO -> reply(JSONObject().put("roomId", "room")
                                .put("roomType", "listen_together").put("needDeviceReconnectConfirm", false))
                            ListenTogetherOperation.STATUS -> reply(JSONObject().put("inRoom", true).put("status", "CONNECTED")
                                .put("roomInfo", room().put("creatorId", 8).put("roomUsers", JSONArray()
                                    .put(JSONObject().put("userId", 7)).put(JSONObject().put("userId", 8)))))
                            ListenTogetherOperation.ACCEPT -> {
                                assertEquals("room", params.getString("roomId"))
                                assertEquals("8", params.get("inviterId").toString())
                                reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room().put("creatorId", 8)
                                    .put("roomUsers", JSONArray().put(JSONObject().put("userId", 7)).put(JSONObject().put("userId", 8)))))
                            }
                            ListenTogetherOperation.SYNC_PLAYLIST_GET -> reply(JSONObject()
                                .put("playlist", JSONObject().put("replace", true).put("playMode", "ORDER_LOOP").put("version", JSONArray())
                                    .put("displayList", JSONObject().put("changed", true).put("result", JSONArray().put("2").put("3")))
                                    .put("randomList", JSONObject().put("changed", true).put("result", JSONArray())))
                                .put("playCommand", JSONObject().put("targetSongId", "3").put("formerSongId", "2")
                                    .put("commandType", "GOTO").put("progress", 23_000).put("playStatus", "PAUSE")))
                            ListenTogetherOperation.PRIVILEGE_GET -> reply(JSONObject().put("result", JSONArray()
                                .put(JSONObject().put("songId", "2").put("playable", true))
                                .put(JSONObject().put("songId", "3").put("playable", true))))
                            ListenTogetherOperation.RELATION_STATISTICS -> reply(JSONObject().put("currentConnectionTime", 42))
                            ListenTogetherOperation.PAT_REPORT -> {
                                assertEquals("room", params.getString("roomId"))
                                assertEquals(true, params.get("selfPat"))
                                reply(JSONObject().put("targetUserId", 7))
                            }
                            ListenTogetherOperation.END -> reply(JSONObject().put("success", true))
                            else -> error("Unexpected accept IO: $operation")
                        })
                    },
                    songDetails = { ids ->
                        assertEquals(listOf(2L, 3L), ids)
                        Result.success(ListenTogetherResponse(JSONObject().put("code", 200)
                            .put("songs", JSONArray().put(JSONObject().put("id", 3)).put(JSONObject().put("id", 2)))))
                    },
                    realtime = { _, _ -> flow {
                        emit(ListenTogetherRealtimeNotice.State("connected"))
                        for (notice in incoming) emit(notice)
                    } },
                    nowMs = { 0 },
                )
                val collector = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                    session.notices.collect { if (it is ListenTogetherSessionNotice.Pat) pats.send(it.targetUserId) }
                }
                try {
                    if (restoring) session.restore("local-device").getOrThrow()
                    else session.accept("room", 8).getOrThrow()
                    val active = session.state.first { it.phase == "connected" && it.listeningTime != null }
                    assertEquals(listOf("2", "3"), host.queue)
                    assertEquals("3", host.currentSong)
                    assertEquals(23_000, host.positionMs)
                    assertTrue(host.paused)
                    assertEquals(42, active.listeningTime!!.secondsAt(0))
                    val admission = if (restoring) ListenTogetherOperation.STATUS else ListenTogetherOperation.ACCEPT
                    assertTrue(calls.indexOf(admission) < calls.indexOf(ListenTogetherOperation.SYNC_PLAYLIST_GET))
                    assertFalse(calls.contains(if (restoring) ListenTogetherOperation.ACCEPT else ListenTogetherOperation.RECONNECT_INFO))
                    session.pat(true).getOrThrow()
                    assertEquals(7L, pats.receive())
                    incoming.send(patMessage(1, sender = 7, target = 7))
                    incoming.send(patMessage(1, sender = 8, target = 7, roomId = "other-room"))
                    incoming.send(patMessage(1, sender = 9, target = 7))
                    incoming.send(patMessage(2, sender = 8, target = 7))
                    assertEquals(7L, pats.receive())
                    incoming.send(patMessage(2, sender = 8, target = 7))
                    incoming.send(patMessage(3, sender = 8, target = 8))
                    assertEquals(8L, pats.receive())
                    session.leave("").getOrThrow()
                    session.state.first { it.phase == "idle" }
                    assertEquals(1, host.clears)
                    assertEquals(1, host.exits)
                } finally { session.closeAndJoin(); collector.cancel() }
            }
        }
    }

    @Test
    fun waiting_invitation_restores_after_restart_and_can_be_ended_without_peer_playback() = runBlocking {
        for (hasReconnectInfo in listOf(false, true)) withTimeout(10_000) {
            val host = ReplayHost()
            val calls = CopyOnWriteArrayList<ListenTogetherOperation>()
            val session = replaySession(7, host, this,
                request = { operation, params ->
                    calls += operation
                    Result.success(when (operation) {
                        ListenTogetherOperation.RECONNECT_INFO -> reply(if (hasReconnectInfo) JSONObject()
                            .put("roomId", "room").put("roomType", "listen_together") else JSONObject())
                        ListenTogetherOperation.STATUS -> reply(JSONObject().put("inRoom", true)
                            .put("status", "WAITING").put("roomInfo", room()))
                        ListenTogetherOperation.PRIVILEGE_GET -> reply(JSONObject().put("result", JSONArray()
                            .put(JSONObject().put("songId", "1").put("playable", true))
                            .put(JSONObject().put("songId", "2").put("playable", true))))
                        ListenTogetherOperation.END -> {
                            assertEquals("room", params.getString("roomId"))
                            reply(JSONObject().put("success", true))
                        }
                        else -> error("Unexpected waiting restore request: $operation")
                    })
                },
                songDetails = { error("A waiting invitation has no peer playlist") },
                realtime = { _, _ -> flow { kotlinx.coroutines.awaitCancellation() } },
                nowMs = { 0 },
            )
            try {
                session.restore("local-device").getOrThrow()
                val restored = session.state.first { it.phase == "waiting" && !it.requestPending }
                assertEquals(1, restored.roomStatus)
                assertEquals(listOf("1", "2"), host.queue)
                assertEquals("1", host.currentSong)
                assertEquals(8_000L, host.positionMs)
                assertFalse(calls.contains(ListenTogetherOperation.SYNC_PLAYLIST_GET))
                assertFalse(calls.contains(ListenTogetherOperation.SYNC_NOTICE))
                session.leave("").getOrThrow()
                session.state.first { it.phase == "idle" }
                assertEquals(1, host.clears)
                assertEquals(1, host.exits)
                assertEquals(1, calls.count { it == ListenTogetherOperation.END })
            } finally { session.closeAndJoin() }
        }
    }

    @Test
    fun restore_waits_for_lookup_and_preserves_other_device_confirmation_without_taking_over() = runBlocking {
        for (confirmation in listOf(false, true)) withTimeout(5_000) {
            run {
                val response = CompletableDeferred<Unit>()
                val queried = CompletableDeferred<Unit>()
                val session = replaySession(7, ReplayHost(), this,
                    request = { operation, _ ->
                        if (operation == ListenTogetherOperation.STATUS) {
                            assertFalse(confirmation)
                            Result.success(reply(JSONObject().put("inRoom", false)))
                        } else {
                            assertEquals(ListenTogetherOperation.RECONNECT_INFO, operation)
                            queried.complete(Unit)
                            response.await()
                            Result.success(reply(if (confirmation) JSONObject().put("roomId", "room")
                                .put("roomType", "listen_together").put("lastConnectDeviceId", "other-device")
                                .put("lastConnectDeviceName", "另一个设备").put("needDeviceReconnectConfirm", true)
                            else JSONObject()))
                        }
                    },
                    songDetails = { error("must not hydrate before device confirmation") },
                    realtime = { _, _ -> error("must not connect before device confirmation") },
                    nowMs = { 0 },
                )
                try {
                    session.restore("local-device").getOrThrow()
                    queried.await()
                    assertTrue(session.state.value.requestPending)
                    response.complete(Unit)
                    val settled = session.state.first { it.generation > 0 && !it.requestPending }
                    assertEquals(if (confirmation) "device_confirmation" else "idle", settled.phase)
                    assertEquals(confirmation, settled.confirmation != null)
                    assertEquals(0, settled.roomStatus)
                } finally { response.complete(Unit); session.closeAndJoin() }
            }
        }
    }

    @Test
    fun focus_recovery_replays_deferred_song_then_local_commands_keep_uploading() = runBlocking {
        for (foregroundRecovery in listOf(false, true)) withTimeout(10_000) {
            run {
                val host = ReplayHost()
                val incoming = Channel<ListenTogetherRealtimeNotice>(Channel.UNLIMITED)
                val applied = Channel<String>(Channel.UNLIMITED)
                val notices = Channel<Unit>(Channel.UNLIMITED)
                val uploads = Channel<JSONObject>(Channel.UNLIMITED)
                val elapsed = AtomicLong()
                val session = replaySession(7, host, this,
                    request = { operation, params -> Result.success(when (operation) {
                        ListenTogetherOperation.ACCEPT -> reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room()
                            .put("creatorId", 8).put("roomUsers", JSONArray().put(JSONObject().put("userId", 7))
                                .put(JSONObject().put("userId", 8)))))
                        ListenTogetherOperation.SYNC_PLAYLIST_GET -> reply(JSONObject()
                            .put("playlist", JSONObject().put("replace", true).put("playMode", "ORDER_LOOP").put("version", JSONArray())
                                .put("displayList", JSONObject().put("changed", true).put("result", JSONArray().put("1").put("2")))
                                .put("randomList", JSONObject().put("changed", false).put("result", JSONArray())))
                            .put("playCommand", JSONObject().put("targetSongId", "1").put("commandType", "PLAY")
                                .put("progress", 0).put("playStatus", "PLAY")))
                        ListenTogetherOperation.PRIVILEGE_GET -> reply(JSONObject().put("result", JSONArray()
                            .put(JSONObject().put("songId", "1").put("playable", true))
                            .put(JSONObject().put("songId", "2").put("playable", true))))
                        ListenTogetherOperation.RELATION_STATISTICS -> reply(JSONObject().put("currentConnectionTime", 1))
                        ListenTogetherOperation.SYNC_NOTICE -> { notices.send(Unit); reply(JSONObject()) }
                        ListenTogetherOperation.PLAY_COMMAND -> { uploads.send(params.getJSONObject("commandInfo")); reply(JSONObject()) }
                        else -> error("Unexpected focus replay IO: $operation")
                    }) },
                    songDetails = { Result.success(ListenTogetherResponse(JSONObject().put("code", 200)
                        .put("songs", JSONArray().put(JSONObject().put("id", 1)).put(JSONObject().put("id", 2))))) },
                    realtime = { _, _ -> flow {
                        emit(ListenTogetherRealtimeNotice.State("connected"))
                        for (notice in incoming) emit(notice)
                    } },
                    nowMs = elapsed::get,
                    onDiagnostic = { if (it.startsWith("sync input=remote_event")) applied.trySend(it) },
                )
                try {
                    session.accept("room", 8).getOrThrow()
                    session.state.first { it.listeningTime != null }
                    // The player already reports regained focus by the time the queued loss is consumed.
                    session.audioFocusLost().getOrThrow()
                    host.focused = false
                    val extension = JSONObject().put("serverExt", JSONObject().put("type", 20000)
                        .put("content", JSONObject().put("roomId", "room").put("serverSeq", 4).put("sendUid", 8)
                            .put("targetSongId", "2").put("commandType", "GOTO").put("progress", 5000).put("playStatus", "PLAY")).toString())
                    incoming.send(ListenTogetherRealtimeNotice.Message("chatroom_msg_im_notice_new", JSONObject()
                        .put("bizType", "listen_together").put("content", JSONObject().put("ext", extension.toString()).toString())))
                    applied.receive()
                    assertTrue(host.actions.tryReceive().isFailure)
                    if (foregroundRecovery) {
                        host.foreground = true
                        session.foregroundResumed().getOrThrow()
                        assertFalse(host.focused)
                    } else {
                        host.focused = true
                        session.dispatchAfterFocusChange().getOrThrow()
                    }
                    assertEquals("select_song", host.actions.receive().getString("type"))
                    notices.receive()
                    host.currentSong = "2"
                    session.localPlayback("GOTO", "1", 5000).getOrThrow()
                    elapsed.set(250)
                    session.checkTrialBoundary().getOrThrow()
                    val command = uploads.receive()
                    assertEquals("GOTO", command.getString("commandType"))
                    assertEquals("2", command.getString("targetSongId"))
                } finally { session.closeAndJoin() }
            }
        }
    }

    @Test
    fun real_rust_compensates_an_early_join_after_connected_while_invitation_is_pending() = runBlocking {
        withTimeout(20000) {
            run {
                val host = ReplayHost()
                val notifications = MutableSharedFlow<ListenTogetherRealtimeNotice>(extraBufferCapacity = 8)
                val subscribed = CompletableDeferred<Unit>()
                val inviting = CompletableDeferred<Unit>()
                val releaseInvite = CompletableDeferred<Unit>()
                val connected = CompletableDeferred<Unit>()
                val elapsedMs = AtomicLong()
                val calls = CopyOnWriteArrayList<ListenTogetherOperation>()
                val privilegeCalls = Channel<JSONObject>(Channel.UNLIMITED)
                val syncReports = Channel<JSONObject>(Channel.UNLIMITED)
                val errors = Channel<ListenTogetherSessionNotice.Error>(Channel.UNLIMITED)
                val session = replaySession(7, host, this,
                    request = { operation, params ->
                        calls += operation
                        Result.success(when (operation) {
                            ListenTogetherOperation.RELATION_STATISTICS -> {
                                assertEquals("room", params.getString("roomId"))
                                assertEquals(listOf(8L, 7L), params.getJSONArray("roomUserIds").numbers())
                                reply(JSONObject().put("currentConnectionTime", 120).put("totalConnectionTime", 9_000))
                            }
                            ListenTogetherOperation.ROOM_CREATE -> reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room()))
                            ListenTogetherOperation.INVITE -> {
                                inviting.complete(Unit)
                                releaseInvite.await()
                                reply(JSONObject().put("result", true))
                            }
                            ListenTogetherOperation.STATUS -> reply(JSONObject().put("inRoom", true).put("status", "CONNECTED")
                                .put("roomInfo", room().put("roomUsers", JSONArray().put(JSONObject().put("userId", 7))
                                    .put(JSONObject().put("userId", 8).put("nickname", "Peer")))))
                            ListenTogetherOperation.PRIVILEGE_GET -> {
                                privilegeCalls.send(JSONObject(params.toString()))
                                reply(JSONObject().put("result", JSONArray().put(JSONObject().put("songId", "1").put("playable", true))
                                    .put(JSONObject().put("songId", "2").put("playable", true))))
                            }
                            ListenTogetherOperation.SYNC_LIST_COMMAND -> {
                                syncReports.send(JSONObject(params.toString()))
                                reply(JSONObject().put("result", true))
                            }
                            ListenTogetherOperation.PLAY_COMMAND, ListenTogetherOperation.SYNC_NOTICE -> reply(JSONObject().put("result", true))
                            else -> error("Unexpected IO in early join replay: $operation")
                        })
                    },
                    songDetails = { error("unexpected details") },
                    realtime = { _, _ -> flow {
                        subscribed.complete(Unit)
                        notifications.collect { emit(it) }
                    } },
                    nowMs = elapsedMs::get,
                )
                val collector = launch { session.notices.collect {
                    if (it is ListenTogetherSessionNotice.Error) errors.send(it)
                    if (it is ListenTogetherSessionNotice.Transport && it.phase == "connected") connected.complete(Unit)
                } }
                try {
                    session.createInvite("songplay_more", inviteeId = 8).getOrThrow()
                    subscribed.await()
                    inviting.await()
                    notifications.emit(ListenTogetherRealtimeNotice.State("connected"))
                    connected.await()
                    session.refreshPrivileges().getOrThrow()
                    assertFalse(calls.contains(ListenTogetherOperation.STATUS))
                    releaseInvite.complete(Unit)
                    val request = privilegeCalls.receive()
                    assertEquals("8", request.get("otherUserId").toString())
                    assertEquals(listOf(1L, 2L), request.getJSONArray("songIds").numbers())
                    assertEquals(listOf("1", "2"), host.policies.receive().getJSONArray("common_playable_song_ids").texts())
                    val report = syncReports.receive().getJSONObject("playlistParam")
                    assertEquals("REPLACE", report.getString("commandType"))
                    assertEquals(0, report.getInt("clientSeq"))
                    val active = session.state.first { it.phase == "connected" && it.listeningTime != null }
                    assertEquals("connected", active.transportPhase)
                    assertEquals(120, active.listeningTime!!.secondsAt(0))
                    assertEquals(1, calls.count { it == ListenTogetherOperation.STATUS })
                    assertTrue(errors.tryReceive().isFailure)
                    elapsedMs.set(5_000)
                    notifications.emit(ListenTogetherRealtimeNotice.State("retry_wait"))
                    val reconnecting = session.state.first {
                        it.transportPhase == "retry_wait" && it.listeningTime?.running == false
                    }
                    assertEquals(125, reconnecting.listeningTime!!.secondsAt(20_000))
                } finally { session.closeAndJoin(); collector.cancel() }
            }
        }
    }

    @Test
    fun real_rust_waits_for_peer_then_refreshes_and_reports_initial_queue_without_losing_other_song_policy() = runBlocking {
        withTimeout(20000) {
            run {
                val host = ReplayHost()
                val notifications = MutableSharedFlow<ListenTogetherRealtimeNotice>(extraBufferCapacity = 8)
                val subscribed = CompletableDeferred<Unit>()
                val privilegeCalls = Channel<JSONObject>(Channel.UNLIMITED)
                val syncReports = Channel<JSONObject>(Channel.UNLIMITED)
                val observedCalls = CopyOnWriteArrayList<ListenTogetherOperation>()
                val failures = Channel<ListenTogetherSessionNotice.Error>(Channel.UNLIMITED)
                val session = replaySession(7, host, this,
                    request = { operation, params ->
                        observedCalls += operation
                        Result.success(when (operation) {
                            ListenTogetherOperation.ROOM_CREATE -> reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room()))
                            ListenTogetherOperation.PRIVILEGE_GET -> {
                                privilegeCalls.send(JSONObject(params.toString()))
                                val results = JSONArray().put(JSONObject().put("songId", "1").put("playable", true))
                                if (!params.has("playScene")) results.put(JSONObject().put("songId", "2").put("playable", true))
                                if (params.getJSONArray("songIds").numbers().contains(3L)) results.put(JSONObject().put("songId", "3").put("playable", true))
                                reply(JSONObject().put("result", results))
                            }
                            ListenTogetherOperation.SYNC_LIST_COMMAND -> {
                                syncReports.send(JSONObject(params.toString()))
                                reply(JSONObject().put("result", true))
                            }
                            ListenTogetherOperation.PLAY_COMMAND, ListenTogetherOperation.SYNC_NOTICE -> reply(JSONObject().put("result", true))
                            ListenTogetherOperation.RELATION_STATISTICS -> reply(JSONObject().put("currentConnectionTime", 0))
                            else -> error("Unexpected IO in session replay: $operation")
                        })
                    },
                    songDetails = { error("owner create should retain hydrated local songs") },
                    realtime = { _, _ -> kotlinx.coroutines.flow.flow {
                        subscribed.complete(Unit)
                        notifications.collect { emit(it) }
                    } },
                    nowMs = { 0 },
                )
                val collector = launch { session.notices.collect { if (it is ListenTogetherSessionNotice.Error) failures.send(it) } }
                try {
                    session.createInvite("songplay_more").getOrThrow()
                    subscribed.await()
                    session.state.first { it.phase == "waiting" }
                    session.refreshPrivileges().getOrThrow()
                    repeat(3) { yield() }
                    assertFalse(observedCalls.contains(ListenTogetherOperation.PRIVILEGE_GET))
                    assertTrue(syncReports.tryReceive().isFailure)
                    assertTrue(failures.tryReceive().isFailure)

                    notifications.emit(joined())
                    val initialRequest = privilegeCalls.receive()
                    assertEquals("8", initialRequest.get("otherUserId").toString())
                    assertEquals(listOf(1L, 2L), initialRequest.getJSONArray("songIds").numbers())
                    val firstPolicy = host.policies.receive()
                    assertEquals(listOf("1", "2"), firstPolicy.getJSONArray("common_playable_song_ids").texts())
                    val initialReport = syncReports.receive()
                    assertEquals("REPLACE", initialReport.getJSONObject("playlistParam").getString("commandType"))
                    assertEquals(0, initialReport.getJSONObject("playlistParam").getInt("clientSeq"))
                    session.state.first { it.phase == "connected" }

                    session.musicStarted().getOrThrow()
                    val musicStart = privilegeCalls.receive()
                    assertEquals(listOf(1L), musicStart.getJSONArray("songIds").numbers())
                    assertEquals("145", musicStart.get("playScene").toString())
                    val refreshed = host.policies.receive()
                    assertEquals(listOf("1", "2"), refreshed.getJSONArray("common_playable_song_ids").texts())
                    assertTrue(refreshed.getJSONObject("raw").has("2"))
                    host.queue = listOf("1", "2", "3")
                    session.localPlaylist(JSONObject().put("type", "add").put("song_ids", JSONArray().put("3"))
                        .put("play_now", false).put("former_song_id", JSONObject.NULL)).getOrThrow()
                    assertEquals(listOf(1L, 2L, 3L), privilegeCalls.receive().getJSONArray("songIds").numbers())
                    assertEquals(listOf("1", "2", "3"), host.policies.receive().getJSONArray("common_playable_song_ids").texts())
                    assertTrue(failures.tryReceive().isFailure)
                } finally {
                    session.closeAndJoin()
                    collector.cancel()
                }
            }
        }
    }

    @Test
    fun real_rust_cleans_local_room_when_the_realtime_channel_requires_login() = runBlocking {
        withTimeout(20000) {
            run {
                val host = ReplayHost()
                val notifications = MutableSharedFlow<ListenTogetherRealtimeNotice>(extraBufferCapacity = 8)
                val subscribed = CompletableDeferred<Unit>()
                val calls = CopyOnWriteArrayList<ListenTogetherOperation>()
                val errors = Channel<ListenTogetherSessionNotice.Error>(Channel.UNLIMITED)
                val session = replaySession(7, host, this,
                    request = { operation, _ ->
                        calls += operation
                        check(operation == ListenTogetherOperation.ROOM_CREATE)
                        Result.success(reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room())))
                    },
                    songDetails = { error("unexpected details") },
                    realtime = { _, _ -> flow {
                        subscribed.complete(Unit)
                        notifications.collect { emit(it) }
                    } },
                    nowMs = { 0 },
                )
                val collector = launch { session.notices.collect { if (it is ListenTogetherSessionNotice.Error) errors.send(it) } }
                try {
                    session.createInvite("songplay_more").getOrThrow()
                    subscribed.await()
                    session.state.first { it.phase == "waiting" }
                    notifications.emit(ListenTogetherRealtimeNotice.Error("需要重新登录", 301))
                    assertEquals(301L, errors.receive().code)
                    session.state.first { it.phase == "idle" }
                    assertEquals(1, host.exits)
                    assertEquals(1, host.clears)
                    assertFalse(calls.contains(ListenTogetherOperation.END))
                } finally { session.closeAndJoin(); collector.cancel() }
            }
        }
    }

    @Test
    fun real_rust_heartbeat_business_rejection_ends_room_but_network_failure_does_not() = runBlocking {
        withTimeout(20000) {
            heartbeatFailureCase(this, ListenTogetherException(488, "房间失效", JSONObject().put("code", 488)), suppressed = false, shouldExit = true)
            heartbeatFailureCase(this, IllegalStateException("network unavailable"), suppressed = false, shouldExit = false)
            heartbeatFailureCase(this, ListenTogetherException(488, "房间失效", JSONObject().put("code", 488)), suppressed = true, shouldExit = false)
        }
    }

    private suspend fun heartbeatFailureCase(scope: CoroutineScope, failure: Throwable, suppressed: Boolean, shouldExit: Boolean) {
        run {
            val host = ReplayHost().apply { suppressInvalidExit = suppressed }
            val calls = CopyOnWriteArrayList<ListenTogetherOperation>()
            val errors = Channel<ListenTogetherSessionNotice.Error>(Channel.UNLIMITED)
            val session = replaySession(7, host, scope,
                request = { operation, _ ->
                    calls += operation
                    when (operation) {
                        ListenTogetherOperation.ROOM_CREATE -> Result.success(reply(JSONObject().put("type", "NEW_ROOM").put("roomInfo", room())))
                        ListenTogetherOperation.HEARTBEAT -> Result.failure(failure)
                        else -> error("Unexpected HTTP after heartbeat failure: $operation")
                    }
                },
                songDetails = { error("unexpected details") },
                realtime = { _, _ -> flow { kotlinx.coroutines.awaitCancellation() } },
                config = JSONObject().put("heartbeat_interval_ms", 25),
                nowMs = { System.nanoTime() / 1_000_000 },
            )
            val collector = scope.launch { session.notices.collect { if (it is ListenTogetherSessionNotice.Error) errors.send(it) } }
            try {
                session.createInvite("songplay_more").getOrThrow()
                session.state.first { it.phase == "waiting" }
                errors.receive()
                if (shouldExit) {
                    session.state.first { it.phase == "idle" }
                    assertEquals(1, host.exits)
                    assertEquals(1, host.clears)
                } else {
                    session.dispatchAfterFocusChange().getOrThrow()
                    assertEquals("waiting", session.state.value.phase)
                    assertEquals(0, host.exits)
                    assertEquals(0, host.clears)
                }
                assertFalse(calls.contains(ListenTogetherOperation.END))
            } finally { session.closeAndJoin(); collector.cancel() }
        }
    }

    private class ReplayHost : ListenTogetherSessionHost {
        val actions = Channel<JSONObject>(Channel.UNLIMITED)
        val policies = Channel<JSONObject>(Channel.UNLIMITED)
        private val privileges = ListenTogetherPlayerPrivileges()
        var suppressInvalidExit = false
        var focused = true
        var foreground = false
        var exits = 0
        var clears = 0
        var queue = listOf("1", "2")
        var currentSong = "1"
        var positionMs = 8_000L
        var paused = false
        override fun currentUserId() = 7L
        override fun currentDeviceId() = "local-device"
        override suspend fun playerSnapshot() = ListenTogetherPlayerSnapshot(
            currentSong, positionMs, 60000, paused, queue, emptyList(), "ORDER_LOOP", queue.indexOf(currentSong),
            true, null, false, focused, true, true, privileges.playableSongIds(queue), privileges.trialWindows,
            roomInvalidExitSuppressed = suppressInvalidExit,
            foreground = foreground,
        )
        override suspend fun checkPlayerEligibility() = ListenTogetherEligibility(true)
        override suspend fun enterMode(session: ListenTogetherSessionKey, canonical: JSONObject?) {
            if (canonical == null) return
            val songs = canonical.getJSONArray("songs")
            queue = List(songs.length()) { songs.getJSONObject(it).get("id").toString() }
            currentSong = queue[canonical.getInt("currentIndex")]
            positionMs = canonical.getLong("progressMs")
            paused = !canonical.getBoolean("playing")
        }
        override suspend fun executePlayerAction(session: ListenTogetherSessionKey, action: JSONObject) { actions.send(action) }
        override suspend fun cacheSongDetails(session: ListenTogetherSessionKey, songs: List<JSONObject>) { }
        override suspend fun updateCommonPrivileges(session: ListenTogetherSessionKey, policy: JSONObject) {
            privileges.apply(policy)
            policies.send(JSONObject(policy.toString()))
        }
        override suspend fun persistRoom(session: ListenTogetherSessionKey, room: JSONObject, status: Int) { }
        override suspend fun persistVersions(session: ListenTogetherSessionKey, versions: JSONArray) { }
        override suspend fun clearRoomState(session: ListenTogetherSessionKey) { clears++ }
        override suspend fun exitMode(session: ListenTogetherSessionKey) { exits++ }
    }

    companion object {
        private fun patMessage(sequence: Long, sender: Long, target: Long, roomId: String = "room"): ListenTogetherRealtimeNotice.Message {
            val serverExt = JSONObject().put("type", 20050).put("content", JSONObject()
                .put("roomId", roomId).put("serverSeq", sequence).put("senderUserId", sender)
                .put("targetUserId", target).put("selfPat", sender == target))
            return ListenTogetherRealtimeNotice.Message("chatroom_msg_im_notice_new", JSONObject()
                .put("bizType", "listen_together").put("content", JSONObject().put("ext", JSONObject()
                    .put("serverExt", serverExt.toString()).toString()).toString()))
        }

        private fun reply(data: JSONObject) = ListenTogetherResponse(JSONObject().put("code", 200).put("data", data))
        private fun room() = JSONObject().put("roomId", "room").put("roomType", "FRIEND").put("chatRoomId", "chat-room")
            .put("creatorId", 7).put("ltType", 0).put("roomUsers", JSONArray().put(JSONObject().put("userId", 7)))
        private fun joined(): ListenTogetherRealtimeNotice.Message {
            val serverExt = JSONObject().put("type", 20002).put("content", JSONObject().put("roomId", "room").put("serverSeq", 1)
                .put("userId", 8).put("nickname", "Peer"))
            val extension = JSONObject().put("serverExt", serverExt.toString())
            val content = JSONObject().put("msgType", 1).put("roomid", "chat-room").put("ext", extension.toString())
            val notification = JSONObject().put("bizType", "listen_together").put("content", content.toString())
            return ListenTogetherRealtimeNotice.Message("chatroom_msg_im_notice_new", notification)
        }
        private fun JSONArray.texts(): List<String> = List(length()) { getString(it) }
        private fun JSONArray.numbers(): List<Long> = List(length()) { getLong(it) }
    }
}
