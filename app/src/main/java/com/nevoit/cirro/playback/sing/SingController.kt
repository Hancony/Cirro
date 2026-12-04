package com.nevoit.cirro.playback.sing

import android.content.Context
import android.util.Log
import com.nevoit.cirro.data.SingModel
import com.nevoit.cirro.data.SingPerformance
import com.nevoit.cirro.data.SingSettingsStore
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val InitialSingVocalLevel = 0.25f

data class SingState(
    val active: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val vocalLevel: Float = InitialSingVocalLevel,
)

class SingController(
    context: Context,
    private val settings: SingSettingsStore,
    scope: CoroutineScope,
) {
    private val context = context.applicationContext
    private val _state = MutableStateFlow(SingState())
    val state = _state.asStateFlow()
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "CirroSing").apply { priority = Thread.NORM_PRIORITY }
    }
    private val loader = Executors.newSingleThreadExecutor { task -> Thread(task, "CirroSingModel") }
    private val revision = AtomicLong()
    @Volatile private var stream: SingStream? = null
    @Volatile private var separator: SingEngine? = null

    internal val needsProcessing: Boolean get() =
        settings.enabled.value && _state.value.active && !_state.value.loading

    init {
        scope.launch {
            combine(settings.enabled, settings.performance, settings.model) { enabled, performance, model ->
                Triple(enabled, performance, model)
            }.collect { (enabled, performance, model) ->
                if (!enabled) _state.update { it.copy(active = false, loading = false, error = null) }
                else if (_state.value.active) _state.update { it.copy(loading = true) }
                reload(performance, model)
            }
        }
    }

    fun setActive(active: Boolean) {
        if (active && !settings.enabled.value) return
        val error = if (active) stream?.formatError else null
        _state.update {
            it.copy(
                active = active && error == null,
                loading = active && error == null,
                error = error,
                vocalLevel = if (active && error == null && !it.active) InitialSingVocalLevel else it.vocalLevel,
            )
        }
        reload(settings.performance.value)
    }

    fun setVocalLevel(level: Float) {
        if (!level.isFinite()) return
        val vocalLevel = level.coerceIn(0f, 1f)
        _state.update { it.copy(vocalLevel = vocalLevel) }
    }

    internal fun openStream(sampleRate: Int, channels: Int): SingStream {
        val next = SingStream(sampleRate, channels)
        val old = stream
        stream = next
        old?.discarded = true
        if (next.formatError != null && _state.value.active) {
            _state.update { it.copy(active = false, loading = false, error = next.formatError) }
            reload(settings.performance.value)
        }
        worker.execute {
            if (stream === next) {
                separator?.reset()
                // An AudioSink reset can enqueue session disposal immediately before this
                // new format arrives. Check ownership here, after that disposal has run.
                if (_state.value.active && separator == null) reload(settings.performance.value)
            }
        }
        return next
    }

    internal fun submit(target: SingStream, samples: FloatArray) {
        target.outstanding.addAndGet(samples.size / target.channels)
        worker.execute {
            if (target.discarded) return@execute
            try {
                val engine = separator.takeIf { settings.enabled.value && _state.value.active && stream === target }
                target.accept(samples, engine, _state.value.vocalLevel)
            } catch (error: Throwable) {
                fail(error, target)
            }
        }
    }

    internal fun endStream(target: SingStream) {
        worker.execute {
            if (target.discarded) return@execute
            try {
                target.finish(separator.takeIf { settings.enabled.value && _state.value.active && stream === target }, _state.value.vocalLevel)
            } catch (error: Throwable) {
                fail(error, target)
            } finally {
                target.finished = true
            }
        }
    }

    internal fun discard(target: SingStream?) {
        target?.discarded = true
        if (target != null && stream === target) {
            stream = null
            revision.incrementAndGet()
            worker.execute { closeSeparator() }
        }
    }

    fun releasePlayback() {
        stream?.discarded = true
        stream = null
        revision.incrementAndGet()
        _state.update { it.copy(active = false, loading = false, error = null) }
        worker.execute { closeSeparator() }
    }

    private fun reload(performance: SingPerformance, model: SingModel = settings.model.value) {
        val request = revision.incrementAndGet()
        if (settings.enabled.value && _state.value.active) _state.update { it.copy(loading = true) }
        worker.execute {
            if (request != revision.get()) return@execute
            stream?.restoreDry()
            closeSeparator()
            if (!settings.enabled.value || !_state.value.active || stream?.formatError != null) return@execute
            _state.update { it.copy(loading = true) }
            // Model parsing/optimization can take seconds. Keep it off the PCM worker so
            // original audio continues flowing while the first session is being prepared.
            loader.execute loading@{
                if (request != revision.get()) return@loading
                try {
                    val next: SingEngine = when (model) {
                        SingModel.ViNnet -> SingSeparator(context, performance.threadCount())
                        SingModel.FourStem -> FourStemSeparator(context, performance.threadCount())
                    }
                    worker.execute {
                        if (request != revision.get() || !settings.enabled.value || !_state.value.active) {
                            next.close()
                        } else {
                            separator = next
                            _state.update { it.copy(loading = false, error = null) }
                        }
                    }
                } catch (error: Throwable) {
                    worker.execute {
                        if (request == revision.get()) fail(error, stream)
                    }
                }
            }
        }
    }

    private fun fail(error: Throwable, target: SingStream?) {
        revision.incrementAndGet()
        Log.e("CirroSing", "Vocal separation failed; restoring original audio", error)
        target?.restoreDry()
        closeSeparator()
        _state.update { it.copy(active = false, loading = false, error = "人声分离暂不可用，已恢复原曲") }
    }

    private fun closeSeparator() {
        val current = separator
        separator = null
        runCatching { current?.close() }.onFailure { error ->
            Log.w("CirroSing", "Failed to release vocal separation session", error)
        }
    }
}
