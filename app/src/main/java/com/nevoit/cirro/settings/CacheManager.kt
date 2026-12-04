package com.nevoit.cirro.settings

import android.content.Context
import coil3.imageLoader
import com.nevoit.cirro.lyrics.data.LyricsStore
import com.nevoit.cirro.playback.PlaybackAudioCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class CacheCategory(val title: String) {
    Audio("音频"),
    Images("图片"),
    Lyrics("歌词"),
}

internal data class CacheUsage(val audio: Long, val images: Long, val lyrics: Long) {
    val total: Long get() = audio + images + lyrics

    operator fun get(category: CacheCategory): Long = when (category) {
        CacheCategory.Audio -> audio
        CacheCategory.Images -> images
        CacheCategory.Lyrics -> lyrics
    }
}

internal class CacheManager(
    context: Context,
    private val audio: PlaybackAudioCache,
    private val lyrics: LyricsStore,
) {
    private val imageLoader = context.applicationContext.imageLoader

    suspend fun usage(): CacheUsage = withContext(Dispatchers.IO) {
        CacheUsage(audio.cacheSize(), imageLoader.diskCache?.size ?: 0L, lyrics.cacheSize())
    }

    suspend fun clear(category: CacheCategory): Unit = withContext(Dispatchers.IO) {
        when (category) {
            CacheCategory.Audio -> audio.clearUnused()
            CacheCategory.Images -> {
                imageLoader.diskCache?.clear()
                imageLoader.memoryCache?.clear()
            }
            CacheCategory.Lyrics -> lyrics.clearCache()
        }
    }
}
