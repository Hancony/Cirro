package com.nevoit.cirro.data

import com.nevoit.cirro.backend.native.NativeCirroBackend

import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.data.model.UserProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTogetherInvitationRepositoryTest {
    @Test
    fun receives_global_invitation_without_a_room_and_fetches_display_details() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            assertEquals(0, fixture.connections)
            val observer = launch { fixture.repository.observe() }
            try {
                fixture.started.receive()
                fixture.notices.send(notice(12))
                val invitation = fixture.repository.state.first { it.invitation != null }.invitation!!
                assertEquals(7L, invitation.userId)
                assertEquals(12L, invitation.version)
                assertEquals("room-1", invitation.roomId)
                assertEquals(8L, invitation.inviterId)
                assertEquals("邀请人", invitation.nickname)
                assertEquals("https://example.com/avatar.jpg", invitation.avatarUrl)
                assertEquals(listOf(ListenTogetherOperation.INVITATION_INFO), fixture.operations)
                assertEquals(12L, fixture.params.single().getLong("invitationVersion"))
            } finally { observer.cancelAndJoin() }
            assertEquals(1, fixture.disconnections)
        }
    }

    @Test
    fun duplicate_and_older_versions_do_not_reopen_dismissed_invites_across_foreground_restarts() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            var observer = launch { fixture.repository.observe() }
            try {
                fixture.started.receive()
                fixture.notices.send(notice(12))
                val invitation = fixture.repository.state.first { it.invitation != null }.invitation!!
                fixture.repository.dismiss(invitation)
                observer.cancelAndJoin()
                observer = launch { fixture.repository.observe() }
                fixture.started.receive()
                fixture.notices.send(notice(12))
                fixture.notices.send(notice(11))
                fixture.notices.send(notice(0))
                fixture.notices.send(ListenTogetherRealtimeNotice.State("barrier"))
                fixture.diagnostics.first { it == "邀请通道：barrier" }
                assertNull(fixture.repository.state.value.invitation)
                assertEquals(1, fixture.operations.size)
            } finally { observer.cancelAndJoin() }
        }
    }

    @Test
    fun hidden_details_advance_the_watermark_without_revoking_the_visible_invitation() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            val observer = launch { fixture.repository.observe() }
            try {
                fixture.started.receive()
                fixture.notices.send(notice(12))
                val invitation = fixture.repository.state.first { it.invitation != null }.invitation!!
                fixture.reply = details(14).put("display", false)
                fixture.notices.send(notice(13))
                fixture.notices.send(notice(14))
                fixture.notices.send(ListenTogetherRealtimeNotice.State("barrier"))
                fixture.diagnostics.first { it == "邀请通道：barrier" }
                assertEquals(invitation, fixture.repository.state.value.invitation)
                assertEquals(2, fixture.operations.size)
            } finally { observer.cancelAndJoin() }
        }
    }

    @Test
    fun account_change_discards_a_native_detail_response_that_cannot_be_physically_cancelled() = runBlocking {
        withTimeout(5_000) {
            val session = MutableStateFlow<Session>(loggedIn(7))
            val requested = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val connections = Channel<Long>(Channel.UNLIMITED)
            val repository = ListenTogetherInvitationRepository(NativeCirroBackend, session,
                realtime = { userId, _, _ -> flow {
                    connections.send(userId)
                    if (userId == 7L) emit(notice(12))
                    kotlinx.coroutines.awaitCancellation()
                } },
                request = { _, _, _ ->
                    requested.complete(Unit)
                    withContext(NonCancellable) { release.await() }
                    Result.success(response(details(12)))
                },
            )
            val observer = launch { repository.observe() }
            try {
                assertEquals(7L, connections.receive())
                requested.await()
                session.value = loggedIn(9)
                yield()
                release.complete(Unit)
                assertEquals(9L, connections.receive())
                assertNull(repository.state.value.invitation)
            } finally {
                release.complete(Unit)
                observer.cancelAndJoin()
            }
        }
    }

    @Test
    fun dismissing_an_invitation_only_changes_local_state() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            val observer = launch { fixture.repository.observe() }
            try {
                fixture.started.receive()
                fixture.notices.send(notice(12))
                val invitation = fixture.repository.state.first { it.invitation != null }.invitation!!
                fixture.repository.dismiss(invitation)
                assertNull(fixture.repository.state.value.invitation)
                assertEquals(listOf(ListenTogetherOperation.INVITATION_INFO), fixture.operations)
                fixture.session.value = loggedIn(9)
                val calls = fixture.operations.size
                fixture.repository.dismiss(invitation)
                assertEquals(calls, fixture.operations.size)
            } finally { observer.cancelAndJoin() }
        }
    }

    @Test
    fun invitations_for_other_admission_flows_are_not_presented_as_friend_invites() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            val observer = launch { fixture.repository.observe() }
            try {
                fixture.started.receive()
                val variants = listOf(
                    JSONObject().put("hadAutoChangeMulti", true),
                    JSONObject().put("groupMembers", org.json.JSONArray().put(JSONObject().put("userId", 8))),
                    JSONObject().put("listeningInviteInfo", JSONObject()),
                    JSONObject().put("joinOrpheus", "orpheus://other-mode"),
                )
                variants.forEachIndexed { index, extra ->
                    val version = 12L + index
                    fixture.reply = details(version).apply {
                        extra.keys().forEach { name -> put(name, extra.get(name)) }
                    }
                    fixture.notices.send(notice(version))
                    fixture.notices.send(ListenTogetherRealtimeNotice.State("barrier-$index"))
                    fixture.diagnostics.first { it == "邀请通道：barrier-$index" }
                    assertNull(fixture.repository.state.value.invitation)
                }
                assertEquals(4, fixture.operations.size)
            } finally { observer.cancelAndJoin() }
        }
    }

    @Test
    fun unverified_accounts_and_other_topics_never_display_an_invitation() = runBlocking {
        withTimeout(5_000) {
            val fixture = Fixture()
            fixture.session.value = Session.LoggedIn(UserProfile())
            val observer = launch { fixture.repository.observe() }
            try {
                yield()
                assertEquals(0, fixture.connections)
                fixture.session.value = loggedIn(7)
                fixture.started.receive()
                fixture.notices.send(ListenTogetherRealtimeNotice.Message("chatroom_msg_im_notice_new", notice(12).serverExt))
                fixture.notices.send(ListenTogetherRealtimeNotice.Message("music_listenTogether", JSONObject().put("subType", "DEVICE_RECONNECT_NOTICE")))
                fixture.notices.send(ListenTogetherRealtimeNotice.State("barrier"))
                fixture.diagnostics.first { it == "邀请通道：barrier" }
                assertNull(fixture.repository.state.value.invitation)
                assertTrue(fixture.operations.isEmpty())
            } finally { observer.cancelAndJoin() }
        }
    }

    private class Fixture {
        val session = MutableStateFlow<Session>(loggedIn(7))
        val notices = Channel<ListenTogetherRealtimeNotice>(Channel.UNLIMITED)
        val started = Channel<Unit>(Channel.UNLIMITED)
        val diagnosticChannel = Channel<String>(Channel.UNLIMITED)
        val diagnostics = kotlinx.coroutines.flow.flow { for (message in diagnosticChannel) emit(message) }
        val operations = mutableListOf<ListenTogetherOperation>()
        val params = mutableListOf<JSONObject>()
        var connections = 0
        var disconnections = 0
        var reply: JSONObject? = null
        val repository = ListenTogetherInvitationRepository(NativeCirroBackend, session,
            realtime = { _, _, _ -> flow {
                connections++
                started.send(Unit)
                try { for (notice in notices) emit(notice) }
                finally { disconnections++ }
            } },
            request = { _, operation, value ->
                operations += operation
                params += value
                when (operation) {
                    ListenTogetherOperation.INVITATION_INFO -> Result.success(response(reply ?: details(value.getLong("invitationVersion"))))
                    else -> error("unexpected request")
                }
            },
            onDiagnostic = { diagnosticChannel.trySend(it) },
        )
    }

    companion object {
        private fun loggedIn(userId: Long) = Session.LoggedIn(UserProfile(userId = userId))
        private fun notice(version: Long) = ListenTogetherRealtimeNotice.Message("music_listenTogether",
            JSONObject().put("subType", "INVITATION_NOTICE")
                .put("data", JSONObject().put("invitationVersion", version)))
        private fun details(version: Long) = JSONObject().put("roomId", "room-1").put("inviterId", 8)
            .put("nickname", "邀请人").put("avatarUrl", "https://example.com/avatar.jpg")
            .put("invitationVersion", version).put("display", true)
        private fun response(data: JSONObject) = ListenTogetherResponse(JSONObject().put("code", 200).put("data", data))
    }
}
