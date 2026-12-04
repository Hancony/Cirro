package com.nevoit.cirro.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class CacheUiState(
    val usage: CacheUsage? = null,
    val busy: Boolean = false,
    val clearing: CacheCategory? = null,
    val error: String? = null,
)

internal class CacheViewModel(private val manager: CacheManager) : ViewModel() {
    private val _state = MutableStateFlow(CacheUiState())
    val state = _state.asStateFlow()

    fun refresh() = runOperation(null)

    fun clear(category: CacheCategory) = runOperation(category)

    fun dismissError() {
        _state.value = _state.value.copy(error = null)
    }

    private fun runOperation(category: CacheCategory?) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, clearing = category, error = null)
        viewModelScope.launch {
            try {
                if (category != null) manager.clear(category)
                val usage = manager.usage()
                _state.value = CacheUiState(usage = usage)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val usage = try {
                    manager.usage()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    _state.value.usage
                }
                _state.value = _state.value.copy(
                    usage = usage, busy = false, clearing = null,
                    error = error.message ?: "读取缓存失败，请重试",
                )
            }
        }
    }
}
