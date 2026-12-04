package com.nevoit.cirro.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

internal class DolbyAtmosSupport {
    private val decoderSupported by lazy {
        runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
                !codec.isEncoder && codec.supportedTypes.any {
                    it.equals(MediaFormat.MIMETYPE_AUDIO_EAC3_JOC, ignoreCase = true)
                }
            }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun isSupported(): Boolean {
        if (decoderSupported) return true
        if (Build.VERSION.SDK_INT < 29) return false
        // A receiver can render Atmos by passthrough even without a local JOC decoder.
        return runCatching {
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_E_AC3_JOC)
                .setSampleRate(48_000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1)
                .build()
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            if (Build.VERSION.SDK_INT >= 33) {
                // The playback sink does not enable offload; passthrough must support bitstream output.
                val support = AudioManager.getDirectPlaybackSupport(format, attributes)
                support and AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED != 0
            } else {
                AudioTrack.isDirectPlaybackSupported(format, attributes)
            }
        }.getOrDefault(false)
    }
}
