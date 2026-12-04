package com.nevoit.cirro.playback

import android.content.Context
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import com.nevoit.cirro.backend.CirroBackend
import com.nevoit.cirro.data.model.ArtistVideo

private const val MvKey = "com.nevoit.cirro.mv"
private const val MvWidthKey = "com.nevoit.cirro.mv_width"
private const val MvHeightKey = "com.nevoit.cirro.mv_height"

internal val MediaItem.isMv: Boolean get() = mediaMetadata.extras?.getBoolean(MvKey) == true

@androidx.annotation.OptIn(UnstableApi::class)
internal fun ArtistVideo.toMvMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId("mv:$id")
    .setUri("cirro://mv/$id")
    .setMimeType("video/mp4")
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(cover.takeIf { it.isNotBlank() }?.toUri())
            .setDurationMs(durationMs.takeIf { it > 0 })
            .setExtras(Bundle().apply {
                putBoolean(MvKey, true)
                putInt(MvWidthKey, width)
                putInt(MvHeightKey, height)
            })
            .build()
    )
    .build()

internal val MediaItem.mvAspectRatio: Float?
    get() {
        val extras = mediaMetadata.extras ?: return null
        val width = extras.getInt(MvWidthKey)
        val height = extras.getInt(MvHeightKey)
        return if (width > 0 && height > 0) width.toFloat() / height else null
    }

@androidx.annotation.OptIn(UnstableApi::class)
internal fun MediaItem.toArtistVideo(): ArtistVideo? {
    if (!isMv) return null
    val id = mediaId.removePrefix("mv:").toLongOrNull()?.takeIf { it > 0L } ?: return null
    val metadata = mediaMetadata
    return ArtistVideo(
        id = id,
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString().orEmpty(),
        cover = metadata.artworkUri?.toString().orEmpty(),
        width = metadata.extras?.getInt(MvWidthKey) ?: 0,
        height = metadata.extras?.getInt(MvHeightKey) ?: 0,
        durationMs = metadata.durationMs?.coerceAtLeast(0L) ?: 0L,
    )
}

/** MV 不进入歌曲缓存；每次打开资源时解析链接，避免列表里的旧直链过期。 */
@UnstableApi
internal class PlaybackMediaDataSource(
    private val context: Context,
    private val backend: CirroBackend,
    private val audioFactory: DataSource.Factory,
) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var source: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        source?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val mv = uri.scheme == SongScheme && uri.authority == "mv"
        val selected = if (mv) DefaultDataSource.Factory(context).createDataSource()
            else audioFactory.createDataSource()
        source = selected
        listeners.forEach(selected::addTransferListener)
        val request = if (mv) {
            val id = requireNotNull(uri.lastPathSegment?.toLongOrNull())
            val url = backend.music.mvUrl(id).getOrElse { throw java.io.IOException("无法获取 MV 播放地址", it) }
            dataSpec.withUri(url.toUri())
        } else dataSpec
        return selected.open(request)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        requireNotNull(source).read(buffer, offset, length)

    override fun getUri() = source?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = source?.responseHeaders.orEmpty()
    override fun close() {
        try { source?.close() } finally { source = null }
    }
}
