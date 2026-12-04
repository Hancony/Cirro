package com.nevoit.cirro.data

import com.nevoit.cirro.data.model.AudioQuality
import com.nevoit.cirro.data.model.SongAudio
import java.io.IOException
import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class SongAudioRequestException(
    message: String,
    val kind: String,
    val code: Int,
    val retryable: Boolean,
    cause: Throwable? = null,
) : IOException(message, cause)

internal fun Throwable.songAudioRequestError(): SongAudioRequestException? =
    generateSequence(this) { it.cause }.filterIsInstance<SongAudioRequestException>().firstOrNull()

internal fun decodeSongAudio(raw: String, json: Json): SongAudio {
    val body = try {
        json.decodeFromString<SongAudioResponse>(raw)
    } catch (error: Exception) {
        throw SongAudioRequestException("播放地址响应格式错误", "response", 0, false, error)
    }
    if (!body.ok) throw SongAudioRequestException(
        body.message.ifEmpty { "获取播放地址失败" }, body.errorKind, body.code, body.retryable,
    )
    if (body.unavailable) throw SongUnavailableException(
        if (body.code == -110) {
            "这首歌不支持「${AudioQuality.fromWire(body.requestedLevel)?.displayName ?: body.requestedLevel}」，换一档试试"
        } else body.message.ifEmpty { "该歌曲暂无可播放的音频" },
    )
    val uri = runCatching { URI(body.url) }.getOrNull()
    if (uri?.scheme !in listOf("http", "https") || uri?.host.isNullOrEmpty() ||
        AudioQuality.fromWire(body.level) !in AudioQuality.supported
    ) throw SongAudioRequestException("播放地址或音质无效", "response", body.code, false)
    return SongAudio(
        url = body.url, level = body.level, type = body.type, sizeBytes = body.size,
        expiresInSeconds = body.expi, gainDb = body.gain, peak = body.peak, md5 = body.md5,
    )
}

@Serializable
private data class SongAudioResponse(
    val ok: Boolean,
    val errorKind: String = "response",
    val code: Int = 0,
    val retryable: Boolean = false,
    val message: String = "",
    val unavailable: Boolean = false,
    val requestedLevel: String = "",
    val url: String = "",
    val level: String = "",
    val type: String = "",
    val size: Long = 0,
    val expi: Long = 0,
    val gain: Double? = null,
    val peak: Double? = null,
    val md5: String = "",
)
