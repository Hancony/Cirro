package com.nevoit.cirro.data

import com.nevoit.cirro.backend.CirroBackend

import com.nevoit.cirro.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class RadioOpening(
    val seed: Song,
    val songs: List<Song>,
    val guestCovers: List<String> = emptyList(),
) {
    val queue: List<Song> get() = listOf(seed) + songs
    val covers: List<String> get() = (listOf(seed.cover) + guestCovers).filter { it.isNotEmpty() }
}

class RadioRepository internal constructor(private val backend: CirroBackend) {
    suspend fun seed(userId: Long): Result<Song> = withContext(Dispatchers.IO) { backend.music.weeklyTopSong(userId) }

    suspend fun next(after: Song, played: Set<Long>): Result<List<Song>> =
        withContext(Dispatchers.IO) { backend.music.radioNext(after.id, played) }

    suspend fun opening(userId: Long): Result<RadioOpening> =
        withContext(Dispatchers.IO) { backend.music.radioOpening(userId) }
}
