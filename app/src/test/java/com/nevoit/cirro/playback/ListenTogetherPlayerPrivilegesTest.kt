package com.nevoit.cirro.playback

import com.nevoit.cirro.data.ListenTogetherTrialWindow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTogetherPlayerPrivilegesTest {
    @Test
    fun new_queue_songs_remain_unknown_while_known_denials_survive_partial_updates() {
        val privileges = ListenTogetherPlayerPrivileges()
        assertNull(privileges.playableSongIds(listOf("1", "2")))
        privileges.apply(policy(mapOf("1" to true, "2" to false)))
        assertEquals(listOf("1"), privileges.playableSongIds(listOf("1", "2")))
        assertEquals(listOf("3", "4"), privileges.playableSongIds(listOf("3", "4")))
        assertEquals(listOf("3"), privileges.playableSongIds(listOf("2", "3")))
        privileges.apply(policy(mapOf("3" to false, "4" to true)))
        assertEquals(emptyList<String>(), privileges.playableSongIds(listOf("2", "3")))
        privileges.apply(policy(mapOf("3" to true)))
        assertEquals(listOf("3"), privileges.playableSongIds(listOf("2", "3")))
        privileges.clear()
        assertNull(privileges.playableSongIds(listOf("2", "3")))
    }

    @Test
    fun partial_updates_preserve_other_trials_without_mutating_previous_snapshots() {
        val privileges = ListenTogetherPlayerPrivileges()
        privileges.apply(policy(mapOf("1" to true, "2" to false), JSONObject()
            .put("1", JSONObject().put("start_ms", 1_000).put("end_ms", 5_000))))
        val previous = privileges.trialWindows
        privileges.apply(policy(mapOf("3" to true), JSONObject()
            .put("3", JSONObject().put("start_ms", 2_000).put("end_ms", 6_000))))
        assertEquals(setOf("1", "3"), privileges.trialWindows.keys)
        privileges.apply(policy(mapOf("1" to true)))
        assertEquals(setOf("3"), privileges.trialWindows.keys)
        assertEquals(mapOf("1" to ListenTogetherTrialWindow(1_000, 5_000)), previous)
        privileges.clear()
        assertTrue(privileges.trialWindows.isEmpty())
    }

    private fun policy(songs: Map<String, Boolean>, windows: JSONObject = JSONObject()) = JSONObject()
        .put("songs", JSONObject(songs.mapValues { JSONObject().put("common_playable", it.value) }))
        .put("common_playable_song_ids", JSONArray(songs.filterValues { it }.keys.toList()))
        .put("trial_windows", windows)
}
