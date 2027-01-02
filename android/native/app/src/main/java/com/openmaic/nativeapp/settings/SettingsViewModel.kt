package com.openmaic.nativeapp.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmaic.nativeapp.provider.ConnectionTestResult
import com.openmaic.nativeapp.provider.ModelConnectionTester
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val baseUrl: String = "",
    val model: String = "",
    val apiKeyInput: String = "",
    val hasApiKey: Boolean = false,
    val testing: Boolean = false,
    val saving: Boolean = false,
    val result: ConnectionTestResult? = null,
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProviderSettingsStore(app)
    private val tester = ModelConnectionTester()

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            store.settings.collect { stored ->
                _uiState.update {
                    it.copy(
                        baseUrl = stored.baseUrl,
                        model = stored.model,
                        hasApiKey = stored.hasApiKey,
                    )
                }
            }
        }
    }

    fun onBaseUrlChange(value: String) {
        _uiState.update { it.copy(baseUrl = value, result = null) }
    }

    fun onModelChange(value: String) {
        _uiState.update { it.copy(model = value, result = null) }
    }

    fun onApiKeyChange(value: String) {
        _uiState.update { it.copy(apiKeyInput = value, result = null) }
    }

    fun save() {
        val state = _uiState.value
        if (state.saving) return
        _uiState.update { it.copy(saving = true) }
        val newKey = state.apiKeyInput.trim().takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            runCatching { store.save(state.baseUrl, state.model, newKey) }
                .onSuccess {
                    _uiState.update { current ->
                        current.copy(
                            saving = false,
                            apiKeyInput = "",
                            hasApiKey = current.hasApiKey || newKey != null,
                            result = ConnectionTestResult(true, "已保存模型设置"),
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            saving = false,
                            result = ConnectionTestResult(false, "保存失败", error.message),
                        )
                    }
                }
        }
    }

    fun testConnection() {
        val state = _uiState.value
        if (state.testing) return
        _uiState.update { it.copy(testing = true, result = null) }
        viewModelScope.launch {
            val key = state.apiKeyInput.trim().takeIf { it.isNotEmpty() }
                ?: runCatching { store.readApiKey() }.getOrNull()
            val result = if (key.isNullOrBlank()) {
                ConnectionTestResult(false, "请先填写并保存 API Key")
            } else {
                tester.test(state.baseUrl, state.model, key)
            }
            _uiState.update { it.copy(testing = false, result = result) }
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            runCatching { store.clearApiKey() }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            hasApiKey = false,
                            result = ConnectionTestResult(true, "已清除保存的 API Key"),
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(result = ConnectionTestResult(false, "清除失败", error.message))
                    }
                }
        }
    }
}
