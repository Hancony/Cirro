package com.nevoit.cirro.playback

import com.nevoit.cirro.data.model.PlayMode
import com.nevoit.cirro.data.model.PlaybackQueue
import com.nevoit.cirro.data.model.QueueEntry
import com.nevoit.cirro.data.model.QueueSource
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.playQueueOf

internal fun togetherQueue(
    ids: List<String>,
    randomIds: List<String>?,
    mode: String,
    position: Int,
    songs: Map<Long, Song>,
    previous: PlaybackQueue,
): PlaybackQueue {
    require(ids.isNotEmpty()) { "同播共享队列为空" }
    val source = QueueSource(title = "同播共享")
    val remaining = previous.entries.groupBy { it.song.id }.mapValues { it.value.toMutableList() }
    val entries = ids.mapIndexed { index, value ->
        val id = value.toLongOrNull() ?: error("同播共享歌曲 ID 无效")
        val song = songs[id] ?: error("同播共享缺少歌曲资料")
        remaining[id]?.removeFirstOrNull()?.copy(song = song, source = source, seq = index, inserted = false, recommended = false)
            ?: playQueueOf(listOf(song), 0, source).entries.single().copy(seq = index)
    }
    val targetId = ids.getOrNull(position) ?: ids.first()
    val ordered = if (mode == "RANDOM" && randomIds != null && randomIds.size == ids.size &&
        randomIds.groupingBy { it }.eachCount() == ids.groupingBy { it }.eachCount()
    ) {
        val pool = entries.groupBy { it.song.id.toString() }.mapValues { it.value.toMutableList() }
        randomIds.map { pool.getValue(it).removeAt(0) }
    } else entries
    val targetUid = entries.getOrNull(position)?.uid ?: entries.first().uid
    return PlaybackQueue(
        entries = ordered,
        currentIndex = ordered.indexOfFirst { it.uid == targetUid }.takeIf { it >= 0 }
            ?: ordered.indexOfFirst { it.song.id.toString() == targetId }.coerceAtLeast(0),
        mode = if (mode == "SINGLE_LOOP") PlayMode.REPEAT_ONE else PlayMode.REPEAT_ALL,
        shuffle = mode == "RANDOM",
        source = source,
    )
}

internal fun PlaybackQueue.togetherMode(): String = when {
    mode == PlayMode.REPEAT_ONE -> "SINGLE_LOOP"
    shuffle -> "RANDOM"
    else -> "ORDER_LOOP"
}

internal fun PlaybackQueue.togetherDisplayList(): List<String> =
    (if (shuffle) entries.sortedBy(QueueEntry::seq) else entries).map { it.song.id.toString() }
