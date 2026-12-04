package com.nevoit.cirro.settings

import android.content.Context
import android.media.MediaCodec
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class DolbyTestState(
    val running: Boolean = false,
    val result: String? = null,
)

@androidx.annotation.OptIn(UnstableApi::class)
internal class DolbyTestViewModel(context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(DolbyTestState())
    val state = _state.asStateFlow()
    private var player: ExoPlayer? = null
    private var decoder: String? = null
    private var input: Format? = null
    private var outputStarted = false
    private var lastAudioError: Exception? = null
    private val timeout = Runnable {
        val reason = lastAudioError?.let(::dolbyTestErrorDetails)
            ?: "15 秒内未能完成解码播放（播放状态 ${player?.playbackState}，暂停原因 ${player?.playbackSuppressionReason}）"
        finish("测试失败：$reason\n${diagnostics()}")
    }

    fun start() {
        if (_state.value.running) return
        decoder = null
        input = null
        outputStarted = false
        lastAudioError = null
        _state.value = DolbyTestState(running = true)
        try {
            val renderers = object : DefaultRenderersFactory(appContext) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean,
                ): AudioSink = object : ForwardingAudioSink(DefaultAudioSink.Builder(context).build()) {
                    // Reject compressed output so MediaCodecAudioRenderer cannot bypass decoding.
                    override fun supportsFormat(format: Format): Boolean =
                        format.sampleMimeType == MimeTypes.AUDIO_RAW && super.supportsFormat(format)

                    override fun getFormatSupport(format: Format): Int =
                        if (format.sampleMimeType == MimeTypes.AUDIO_RAW) super.getFormatSupport(format)
                        else AudioSink.SINK_FORMAT_UNSUPPORTED

                    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport =
                        AudioOffloadSupport.DEFAULT_UNSUPPORTED
                }
            }.setEnableDecoderFallback(true)
            val testPlayer = ExoPlayer.Builder(appContext, renderers)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true,
                )
                .setHandleAudioBecomingNoisy(true)
                .build()
            player = testPlayer
            testPlayer.addAnalyticsListener(object : AnalyticsListener {
                override fun onAudioDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    if (player === testPlayer) decoder = decoderName
                }

                override fun onAudioInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?,
                ) {
                    if (player === testPlayer) input = format
                }

                override fun onAudioPositionAdvancing(
                    eventTime: AnalyticsListener.EventTime,
                    playoutStartSystemTimeMs: Long,
                ) {
                    if (player === testPlayer) outputStarted = true
                }

                override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
                    if (player === testPlayer) lastAudioError = audioCodecError
                }

                override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                    if (player === testPlayer) lastAudioError = audioSinkError
                }
            })
            testPlayer.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (player !== testPlayer) return
                    finish("测试失败：${dolbyTestErrorDetails(error)}\n${diagnostics()}")
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (player !== testPlayer || playbackState != Player.STATE_ENDED) return
                    val passed = decoder != null && outputStarted && input?.sampleMimeType == MimeTypes.AUDIO_E_AC3_JOC
                    finish(if (passed) "解码播放成功\n${diagnostics()}"
                        else "测试失败：未确认杜比音频已通过解码器输出\n${diagnostics()}")
                }
            })
            testPlayer.setMediaItem(MediaItem.fromUri("asset:///audio/dolby_atmos_test.mp4"))
            handler.postDelayed(timeout, 15_000)
            testPlayer.prepare()
            testPlayer.play()
        } catch (error: Exception) {
            finish("测试失败：${dolbyTestErrorDetails(error)}\n${diagnostics()}")
        }
    }

    fun stop() {
        if (_state.value.running) finish("测试已停止")
    }

    private fun diagnostics(): String = buildString {
        append("解码器：${decoder ?: "未初始化"}")
        input?.let { append("\n输入：${it.sampleMimeType} · ${it.sampleRate} Hz · ${it.channelCount} 声道") }
        append("\nPCM 输出：${if (outputStarted) "已开始播放" else "未开始播放"}")
    }

    private fun finish(result: String) {
        // Analytics events can remain queued after release; they must not complete a later test.
        val previous = player
        player = null
        handler.removeCallbacks(timeout)
        previous?.release()
        _state.value = DolbyTestState(result = result)
    }

    override fun onCleared() {
        handler.removeCallbacks(timeout)
        player?.release()
        player = null
    }
}

internal fun dolbyTestErrorDetails(error: Throwable): String = buildList {
    val visited = mutableSetOf<Throwable>()
    var cause: Throwable? = error
    while (cause != null && visited.add(cause)) {
        val current = cause
        add(buildString {
            if (current is PlaybackException) append("${current.errorCodeName} (${current.errorCode}) · ")
            append(current.javaClass.simpleName)
            current.message?.takeIf(String::isNotBlank)?.let { append(": $it") }
            if (current is MediaCodec.CodecException) append(" · ${current.diagnosticInfo}")
        })
        cause = current.cause
    }
}.joinToString("\n")
