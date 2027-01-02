package com.openmaic.nativeapp.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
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
    val teacher: TeacherProfile = TeacherProfile(),
    val teacherSaving: Boolean = false,
    val teacherNotice: ConnectionTestResult? = null,
    val avatarImporting: Boolean = false,
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProviderSettingsStore(app)
    private val teacherStore = TeacherSettingsStore(app)
    private val avatarStore = TeacherAvatarStore(app)
    private val tester = ModelConnectionTester()
    private var persistedTeacher = TeacherProfile()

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
        viewModelScope.launch {
            teacherStore.settings.collect { stored ->
                persistedTeacher = stored
                _uiState.update { it.copy(teacher = stored) }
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

    fun onTeacherNameChange(value: String) {
        _uiState.update {
            it.copy(teacher = it.teacher.copy(name = value.take(24)), teacherNotice = null)
        }
    }

    fun onTeacherStyleChange(styleKey: String) {
        _uiState.update {
            it.copy(teacher = it.teacher.copy(styleKey = styleKey), teacherNotice = null)
        }
    }

    fun onTeacherCustomPromptChange(value: String) {
        _uiState.update {
            it.copy(
                teacher = it.teacher.copy(customPrompt = value.take(200)),
                teacherNotice = null,
            )
        }
    }

    fun onTeacherPresetChange(presetId: String) {
        val current = _uiState.value.teacher
        discardPendingAvatar(current.avatarImage)
        _uiState.update {
            it.copy(
                teacher = it.teacher.copy(avatarPreset = presetId, avatarImage = ""),
                teacherNotice = null,
            )
        }
    }

    fun onTeacherAvatarPicked(uri: Uri) {
        if (_uiState.value.avatarImporting) return
        _uiState.update { it.copy(avatarImporting = true, teacherNotice = null) }
        viewModelScope.launch {
            runCatching { avatarStore.import(uri) }
                .onSuccess { name ->
                    val old = _uiState.value.teacher.avatarImage
                    if (old.isNotBlank() && old != name && old != persistedTeacher.avatarImage) {
                        avatarStore.delete(old)
                    }
                    _uiState.update {
                        it.copy(
                            teacher = it.teacher.copy(avatarImage = name),
                            avatarImporting = false,
                            teacherNotice = ConnectionTestResult(true, "已选择新头像，记得点保存"),
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            avatarImporting = false,
                            teacherNotice = ConnectionTestResult(
                                false,
                                error.message ?: "头像导入失败",
                            ),
                        )
                    }
                }
        }
    }

    fun onTeacherCustomAvatarRemoved() {
        val current = _uiState.value.teacher
        discardPendingAvatar(current.avatarImage)
        _uiState.update {
            it.copy(
                teacher = it.teacher.copy(avatarImage = ""),
                teacherNotice = null,
            )
        }
    }

    fun onTeacherVoiceChange(voiceName: String) {
        _uiState.update {
            it.copy(teacher = it.teacher.copy(voiceName = voiceName), teacherNotice = null)
        }
    }

    fun onTeacherRateChange(value: Float) {
        _uiState.update {
            it.copy(teacher = it.teacher.copy(voiceRate = value), teacherNotice = null)
        }
    }

    fun onTeacherPitchChange(value: Float) {
        _uiState.update {
            it.copy(teacher = it.teacher.copy(voicePitch = value), teacherNotice = null)
        }
    }

    fun onTeacherAutoSpeakChange(value: Boolean) {
        _uiState.update {
            it.copy(teacher = it.teacher.copy(autoSpeak = value), teacherNotice = null)
        }
    }

    fun saveTeacher() {
        val state = _uiState.value
        if (state.teacherSaving) return
        val draft = state.teacher.normalized()
        _uiState.update { it.copy(teacherSaving = true, teacherNotice = null) }
        viewModelScope.launch {
            runCatching { teacherStore.save(draft) }
                .onSuccess {
                    val previousAvatar = persistedTeacher.avatarImage
                    if (previousAvatar.isNotBlank() && previousAvatar != draft.avatarImage) {
                        avatarStore.delete(previousAvatar)
                    }
                    persistedTeacher = draft
                    _uiState.update {
                        it.copy(
                            teacher = draft,
                            teacherSaving = false,
                            teacherNotice = ConnectionTestResult(true, "老师设置已保存"),
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            teacherSaving = false,
                            teacherNotice = ConnectionTestResult(false, "保存失败", error.message),
                        )
                    }
                }
        }
    }

    private fun discardPendingAvatar(name: String) {
        if (name.isNotBlank() && name != persistedTeacher.avatarImage) {
            avatarStore.delete(name)
        }
    }

    override fun onCleared() {
        val current = _uiState.value.teacher.avatarImage
        if (current.isNotBlank() && current != persistedTeacher.avatarImage) {
            avatarStore.delete(current)
        }
        super.onCleared()
    }
}
