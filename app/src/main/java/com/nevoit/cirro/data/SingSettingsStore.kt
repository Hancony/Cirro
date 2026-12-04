package com.nevoit.cirro.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SingModel(val displayName: String, val description: String) {
    ViNnet("Clarity", "分离质量优先，性能要求较高"),
    FourStem("Breeze", "性能开销约为 Clarity 的 1/3～1/2，因设备而异"),
}

enum class SingPerformance(val displayName: String, val description: String) {
    Auto("自动", "根据可用处理器选择线程数"),
    Eco("省电", "使用 2 个推理线程"),
    Performance("性能优先", "使用最多 4 个推理线程"),
    ;

    internal fun threadCount(): Int {
        val available = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return when (this) {
            Auto -> (available / 2).coerceIn(2, 4)
            Eco -> 2
            Performance -> 4
        }.coerceAtMost(available)
    }
}

class SingSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("cirro_sing", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow(preferences.getBoolean("enabled", true))
    val enabled = _enabled.asStateFlow()
    private val _model = MutableStateFlow(
        SingModel.entries.firstOrNull {
            it.name == preferences.getString("model", null)
        } ?: SingModel.ViNnet,
    )
    val model = _model.asStateFlow()
    private val _performance = MutableStateFlow(
        SingPerformance.entries.firstOrNull {
            it.name == preferences.getString("performance", null)
        } ?: SingPerformance.Auto,
    )
    val performance = _performance.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("enabled", enabled) }
        _enabled.value = enabled
    }

    fun setPerformance(performance: SingPerformance) {
        preferences.edit { putString("performance", performance.name) }
        _performance.value = performance
    }

    fun setModel(model: SingModel) {
        if (_model.value == model) return
        preferences.edit { putString("model", model.name) }
        _model.value = model
    }
}
