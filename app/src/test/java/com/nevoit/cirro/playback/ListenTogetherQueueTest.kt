package com.nevoit.cirro.playback

import com.nevoit.cirro.data.model.PlayMode
import com.nevoit.cirro.data.model.PlaybackQueue
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.playQueueOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTogetherQueueTest {
    private val songs = listOf(Song(1, "一"), Song(2, "二"), Song(3, "三")).associateBy { it.id }

    @Test
    fun admission_installs_the_canonical_queue_and_selects_its_target_in_random_order() {
        val model = togetherQueue(listOf("1", "2", "3"), listOf("3", "1", "2"), "RANDOM", 1, songs, PlaybackQueue())
        assertEquals(listOf(3L, 1L, 2L), model.entries.map { it.song.id })
        assertEquals(2L, model.entries[model.currentIndex].song.id)
        assertEquals(listOf("1", "2", "3"), model.togetherDisplayList())
        assertEquals("RANDOM", model.togetherMode())
        assertFalse(model.radio)
        assertFalse(model.infinite)
    }

    @Test
    fun remote_rebuild_keeps_existing_entry_identity_and_handles_repeated_songs() {
        val old = playQueueOf(listOf(songs.getValue(1), songs.getValue(1), songs.getValue(2)), 1, null)
        val rebuilt = togetherQueue(listOf("1", "2", "1"), null, "SINGLE_LOOP", 2, songs, old)
        assertEquals(old.entries[0].uid, rebuilt.entries[0].uid)
        assertEquals(old.entries[1].uid, rebuilt.entries[2].uid)
        assertEquals(old.entries[1].uid, rebuilt.entries[rebuilt.currentIndex].uid)
        assertEquals(3, rebuilt.entries.map { it.uid }.distinct().size)
        assertEquals(PlayMode.REPEAT_ONE, rebuilt.mode)
    }

    @Test
    fun an_invalid_random_list_cannot_drop_or_duplicate_canonical_songs() {
        val model = togetherQueue(listOf("1", "2", "3"), listOf("1", "1", "2"), "RANDOM", 2, songs, PlaybackQueue())
        assertEquals(listOf(1L, 2L, 3L), model.entries.map { it.song.id })
        assertEquals(3L, model.entries[model.currentIndex].song.id)
    }

    @Test
    fun local_reordering_is_reported_in_its_actual_order_when_random_is_off() {
        val old = playQueueOf(songs.values.toList(), 0, null)
        val reordered = old.copy(entries = listOf(old.entries[0], old.entries[2], old.entries[1]))
        assertEquals(listOf("1", "3", "2"), reordered.togetherDisplayList())
    }

    @Test
    fun missing_metadata_never_installs_a_silent_placeholder_song() {
        assertTrue(runCatching {
            togetherQueue(listOf("1", "4"), null, "ORDER_LOOP", 0, songs, PlaybackQueue())
        }.isFailure)
    }
}
