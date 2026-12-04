package com.nevoit.cirro.data

import com.nevoit.cirro.backend.native.NativeCirroBackend

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ListenTogetherSessionTest {
    @Test fun construction_stays_local_until_an_explicit_request() = runBlocking {
        val host = RecordingHost()
        val calls = AtomicInteger()
        val session = ListenTogetherSession(NativeCirroBackend, 7, host, this, nowMs = { 0 }, transport = { _, _ ->
            calls.incrementAndGet(); error("not started")
        })
        assertEquals(0, calls.get())
        assertEquals("idle", session.state.value.phase)
        session.closeAndJoin()
        assertTrue(session.state.value.closed)
        assertEquals(0, calls.get())
    }

    @Test fun closing_drops_a_network_request_that_returns_after_cancellation() = runBlocking {
        withTimeout(10_000) {
            val host = RecordingHost()
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val returned = CompletableDeferred<Unit>()
            val session = replaySession(7, host, this,
                request = { _, _ ->
                    started.complete(Unit)
                    withContext(NonCancellable) { release.await() }
                    returned.complete(Unit)
                    Result.success(ListenTogetherResponse(JSONObject().put("code", 200)))
                }, songDetails = { error("unexpected details") },
                realtime = { _, _ -> flow { error("must not bind") } }, nowMs = { 0 })
            try {
                session.createInvite("test").getOrThrow()
                started.await()
                session.closeAndJoin()
                release.complete(Unit)
                returned.await()
                assertTrue(session.state.value.closed)
                assertEquals(0, host.enters)
                assertEquals(0, host.persists)
            } finally { release.complete(Unit); session.closeAndJoin() }
        }
    }

    @Test fun a_changed_account_is_rejected_before_new_work() = runBlocking {
        val host = RecordingHost().apply { owner = 8 }
        val session = ListenTogetherSession(NativeCirroBackend, 7, host, this, nowMs = { 0 }, transport = { _, _ -> error("must not access another account") })
        try { assertTrue(session.createInvite("test").isFailure); assertTrue(session.status().isFailure) }
        finally { session.closeAndJoin() }
    }

    private class RecordingHost : ListenTogetherSessionHost {
        var owner: Long? = 7
        var enters = 0
        var persists = 0
        override fun currentUserId() = owner
        override fun currentDeviceId() = "device"
        override suspend fun checkPlayerEligibility() = ListenTogetherEligibility(true)
        override suspend fun playerSnapshot() = ListenTogetherPlayerSnapshot(
            "1", 0, 60000, false, listOf("1"), emptyList(), "ORDER_LOOP", 0,
            true, null, false, true, true, true, null, emptyMap(),
        )
        override suspend fun enterMode(session: ListenTogetherSessionKey, canonical: JSONObject?) { enters++ }
        override suspend fun executePlayerAction(session: ListenTogetherSessionKey, action: JSONObject) {}
        override suspend fun cacheSongDetails(session: ListenTogetherSessionKey, songs: List<JSONObject>) {}
        override suspend fun updateCommonPrivileges(session: ListenTogetherSessionKey, policy: JSONObject) {}
        override suspend fun persistRoom(session: ListenTogetherSessionKey, room: JSONObject, status: Int) { persists++ }
        override suspend fun persistVersions(session: ListenTogetherSessionKey, versions: JSONArray) {}
        override suspend fun clearRoomState(session: ListenTogetherSessionKey) {}
        override suspend fun exitMode(session: ListenTogetherSessionKey) {}
    }
}
