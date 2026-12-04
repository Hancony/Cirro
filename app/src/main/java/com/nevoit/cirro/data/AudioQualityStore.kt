package com.nevoit.cirro.data

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.nevoit.cirro.data.model.AudioQuality
import com.nevoit.cirro.data.model.PreviousTrackBehavior
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 音质和音量平衡设置的落盘。
 *
 * 设置不包含凭据，明文进 SharedPreferences 就够 —— 用不上
 * [SessionStore] 那套 AndroidKeyStore 加密。
 *
 * [quality] 是当前网络选择的档位，[resolved] 是服务端实际给的档位，
 * [volumeBalance] 控制输出链上的响度归一。
 *
 * 默认音质为标准，音量平衡保持开启。
 */
class AudioQualityStore(context: Context, private val scope: CoroutineScope) {

    private val prefs = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val dolbySupport = DolbyAtmosSupport()
    private val _dolbySupported = MutableStateFlow(false)
    val dolbySupported = _dolbySupported.asStateFlow()
    private var capabilityCheck: Job? = null
    private var configuredQualities = NetworkAudioQuality.restore(
        prefs.getString(KeyQuality, null),
        prefs.getString(KeyWifiQuality, null),
        prefs.getString(KeyMobileQuality, null),
    )
    private val _networkQualities = MutableStateFlow(configuredQualities.forDevice(dolbySupported = false))
    internal val networkQualities = _networkQualities.asStateFlow()
    @Volatile private var lastNetwork = AudioNetwork.Wifi

    private val _quality = MutableStateFlow(current)

    val quality: StateFlow<AudioQuality> = _quality.asStateFlow()

    private val _volumeBalance = MutableStateFlow(prefs.getBoolean(KeyVolumeBalance, true))

    val volumeBalance: StateFlow<Boolean> = _volumeBalance.asStateFlow()

    private val _preservePitch = MutableStateFlow(prefs.getBoolean(KeyPreservePitch, true))
    val preservePitch = _preservePitch.asStateFlow()

    private val _progressiveFastForward = MutableStateFlow(prefs.getBoolean(KeyProgressiveFastForward, true))
    val progressiveFastForward = _progressiveFastForward.asStateFlow()

    private val _previousTrackBehavior = MutableStateFlow(
        PreviousTrackBehavior.entries.firstOrNull {
            it.name == prefs.getString(KeyPreviousTrackBehavior, null)
        } ?: PreviousTrackBehavior.RestartCurrent,
    )
    val previousTrackBehavior = _previousTrackBehavior.asStateFlow()

    private val resolvedState = ResolvedAudioQualityState()

    val resolved: StateFlow<Map<String, ResolvedAudioQuality>> = resolvedState.resolved

    /** 当前档位。播放器每换一次直链读一次，不是热路径。 */
    val current: AudioQuality get() = _networkQualities.value[currentNetwork()]

    fun isSelectable(quality: AudioQuality): Boolean = quality in AudioQuality.supported &&
        (quality != AudioQuality.DOLBY || _dolbySupported.value)

    fun set(quality: AudioQuality) {
        set(currentNetwork(), quality)
    }

    fun set(network: AudioNetwork, quality: AudioQuality) {
        if (quality == AudioQuality.DOLBY && !_dolbySupported.value) return
        val next = configuredQualities.with(network, quality)
        if (next == configuredQualities) return
        prefs.edit {
            putString(if (network == AudioNetwork.Wifi) KeyWifiQuality else KeyMobileQuality, quality.wire)
        }
        configuredQualities = next
        _networkQualities.value = next.forDevice(_dolbySupported.value)
        _quality.value = current
    }

    // 与应用同寿命，回调切回主线程，与设置写入及预加载更新保持同一时序。
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { _quality.value = current }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            _quality.value = current
        }
        override fun onLost(network: Network) { _quality.value = current }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refreshDolbySupport()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refreshDolbySupport()
    }

    private fun refreshDolbySupport() {
        capabilityCheck?.cancel()
        capabilityCheck = scope.launch(Dispatchers.Main.immediate) {
            val supported = withContext(Dispatchers.Default) { dolbySupport.isSupported() }
            val next = configuredQualities.forDevice(supported)
            if (next != configuredQualities) {
                prefs.edit {
                    putString(KeyWifiQuality, next.wifi.wire)
                    putString(KeyMobileQuality, next.mobile.wire)
                }
                configuredQualities = next
            }
            _dolbySupported.value = supported
            _networkQualities.value = next
            _quality.value = current
        }
    }

    init {
        val handler = Handler(Looper.getMainLooper())
        connectivity.registerDefaultNetworkCallback(networkCallback, handler)
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, handler)
        refreshDolbySupport()
    }

    private fun currentNetwork(): AudioNetwork {
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?: return lastNetwork
        val network = if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        ) AudioNetwork.Mobile else AudioNetwork.Wifi
        lastNetwork = network
        return network
    }

    fun setVolumeBalance(enabled: Boolean) {
        if (enabled == _volumeBalance.value) return
        prefs.edit { putBoolean(KeyVolumeBalance, enabled) }
        _volumeBalance.value = enabled
    }

    fun setPreviousTrackBehavior(behavior: PreviousTrackBehavior) {
        if (behavior == _previousTrackBehavior.value) return
        prefs.edit { putString(KeyPreviousTrackBehavior, behavior.name) }
        _previousTrackBehavior.value = behavior
    }

    fun setPreservePitch(enabled: Boolean) {
        if (enabled == _preservePitch.value) return
        prefs.edit { putBoolean(KeyPreservePitch, enabled) }
        _preservePitch.value = enabled
    }

    fun setProgressiveFastForward(enabled: Boolean) {
        if (enabled == _progressiveFastForward.value) return
        prefs.edit { putBoolean(KeyProgressiveFastForward, enabled) }
        _progressiveFastForward.value = enabled
    }

    /**
     * 按 MediaItem 的 customCacheKey 记录实际档位，避免下一首的预加载覆盖当前条目。
     * 加载线程写入，主线程读取或裁剪；未知档位清除旧结果，不能沿用之前的标签。
     * 请求档位必须来自该音源，不能用已经改过的当前设置倒推，否则切歌会复用旧标签。
     */
    fun reportResolved(key: String, songId: Long, level: String, requestedQuality: AudioQuality? = null) =
        resolvedState.report(key, songId, level, requestedQuality)

    fun retainResolved(keys: Set<String>) = resolvedState.retain(keys)

    fun restorePlaybackQuality(snapshot: PlaybackSnapshot) {
        val entry = snapshot.queue.entries.getOrNull(snapshot.queue.currentIndex) ?: return
        val quality = snapshot.resolvedAudioQuality ?: return
        resolvedState.restore("${entry.song.id}@${entry.uid}", quality)
    }

    private companion object {
        const val PrefsName = "cirro_playback"

        // 键名带 _level 后缀是**故意的**：早期版本用旧键 `audio_quality` 且默认"极高"，
        // 若当时在面板里点过某档就会留下旧值。换键名让旧值失效，保证首次运行回到默认档。
        const val KeyQuality = "audio_quality_level"
        const val KeyWifiQuality = "audio_quality_wifi"
        const val KeyMobileQuality = "audio_quality_mobile"
        const val KeyVolumeBalance = "volume_balance"
        const val KeyPreservePitch = "preserve_pitch_at_speed"
        const val KeyProgressiveFastForward = "progressive_fast_forward"
        const val KeyPreviousTrackBehavior = "previous_track_behavior"
    }
}
