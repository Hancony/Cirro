package com.nevoit.cirro.data

import com.nevoit.cirro.data.model.AudioQuality

enum class AudioNetwork(val title: String) {
    Wifi("Wi-Fi"),
    Mobile("移动网络"),
}

internal data class NetworkAudioQuality(
    val wifi: AudioQuality,
    val mobile: AudioQuality,
) {
    operator fun get(network: AudioNetwork): AudioQuality = when (network) {
        AudioNetwork.Wifi -> wifi
        AudioNetwork.Mobile -> mobile
    }

    fun forDevice(dolbySupported: Boolean): NetworkAudioQuality {
        if (dolbySupported) return this
        fun supported(quality: AudioQuality) =
            if (quality == AudioQuality.DOLBY) AudioQuality.HIRES else quality
        return copy(wifi = supported(wifi), mobile = supported(mobile))
    }

    fun with(network: AudioNetwork, quality: AudioQuality): NetworkAudioQuality {
        require(quality in AudioQuality.supported) { "Unsupported audio quality: ${quality.wire}" }
        return when (network) {
            AudioNetwork.Wifi -> copy(wifi = quality)
            AudioNetwork.Mobile -> copy(mobile = quality)
        }
    }

    companion object {
        fun restore(legacy: String?, wifi: String?, mobile: String?): NetworkAudioQuality {
            fun supported(value: String?) = AudioQuality.fromWire(value.orEmpty())
                ?.takeIf { it in AudioQuality.supported }

            val fallback = supported(legacy) ?: AudioQuality.STANDARD
            return NetworkAudioQuality(supported(wifi) ?: fallback, supported(mobile) ?: fallback)
        }
    }
}
