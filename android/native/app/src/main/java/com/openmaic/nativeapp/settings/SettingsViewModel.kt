package com.openmaic.nativeapp.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmaic.nativeapp.provider.ConnectionTestResult
import com.openmaic.nativeapp.provider.ModelConnectionTester
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class SettingsUiState(
    val baseUrl: String = "",
    val model: String = "",
    val apiKeyInput: String = "",
    val hasApiKey: Boolean = false,
    val testing: Boolean = false,
    val saving: Boolean = false,
    val modelDeleting: Boolean = false,
    val result: ConnectionTestResult? = null,
    val teacher: TeacherProfile = TeacherProfile(),
    val teacherLoaded: Boolean = false,
    val teacherSaving: Boolean = false,
    val teacherNotice: ConnectionTestResult? = null,
    val avatarImporting: Boolean = false,
    val fishKeyInput: String = "",
    val hasFishKey: Boolean = false,
    val externalKeyInput: String = "",
    val hasExternalKey: Boolean = false,
    val voiceSample: VoiceSample? = null,
    val voiceSampleImporting: Boolean = false,
    val voiceCloning: Boolean = false,
    val voiceDeleting: Boolean = false,
    val voiceNotice: ConnectionTestResult? = null,
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProviderSettingsStore(app)
    private val teacherStore = TeacherSettingsStore(app)
    private val voiceKeyStore = CustomVoiceKeyStore(app)
    private val externalKeyStore = ExternalTtsKeyStore(app)
    private val avatarStore = TeacherAvatarStore(app)
    private val voiceSamples = VoiceSampleStore(app)
    private val fishClient = FishAudioClient()
    private val tester = ModelConnectionTester()
    private var persistedTeacher = TeacherProfile()
    private val persistedTeacherState = MutableStateFlow(TeacherProfile())
    private val teacherWriteMutex = Mutex()
    private val teacherAutoSaveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var teacherAutoSaveJob: Job? = null

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /**
     * The profile that speech and the classroom should use right now. It is the
     * editable draft, except that an incomplete remote-voice draft keeps the
     * last working selection until it becomes valid again.
     */
    val activeTeacher: StateFlow<TeacherProfile> =
        combine(_uiState, persistedTeacherState) { state, persisted ->
            if (!state.teacherLoaded) {
                state.teacher
            } else {
                TeacherAutoSave.prepare(
                    draft = state.teacher,
                    persisted = persisted,
                    hasFishKey = state.hasFishKey,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, TeacherProfile())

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
                persistedTeacherState.value = stored
                _uiState.update { state ->
                    if (state.teacherLoaded) {
                        // Later emissions come from our own writes. Keep the
                        // editable draft so a background save cannot replace
                        // text the user is still typing.
                        state
                    } else {
                        state.copy(teacher = stored, teacherLoaded = true)
                    }
                }
            }
        }
        viewModelScope.launch {
            voiceKeyStore.hasApiKey.collect { hasKey ->
                _uiState.update { it.copy(hasFishKey = hasKey) }
                // A newly available key may be what makes a selected custom
                // voice usable; save that pending selection now.
                scheduleTeacherAutoSave()
            }
        }
        viewModelScope.launch {
            externalKeyStore.hasApiKey.collect { hasKey ->
                _uiState.update { it.copy(hasExternalKey = hasKey) }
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
        if (state.saving || state.modelDeleting) return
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
        if (state.testing || state.modelDeleting) return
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
        if (_uiState.value.modelDeleting) return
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

    fun deleteModelConfig() {
        val state = _uiState.value
        if (state.modelDeleting || state.saving || state.testing) return
        val hasConfig = state.baseUrl.isNotBlank() || state.model.isNotBlank() ||
            state.hasApiKey || state.apiKeyInput.isNotBlank()
        if (!hasConfig) return
        _uiState.update { it.copy(modelDeleting = true, result = null) }
        viewModelScope.launch {
            try {
                store.clear()
                _uiState.update {
                    it.copy(
                        baseUrl = "",
                        model = "",
                        apiKeyInput = "",
                        hasApiKey = false,
                        modelDeleting = false,
                        result = ConnectionTestResult(true, "已删除模型配置和保存的 API Key"),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        modelDeleting = false,
                        result = ConnectionTestResult(false, "删除模型配置失败", e.message),
                    )
                }
            }
        }
    }

    fun onTeacherNameChange(value: String) {
        editTeacher { it.copy(name = value.take(24)) }
    }

    fun onTeacherStyleChange(styleKey: String) {
        editTeacher { it.copy(styleKey = styleKey) }
    }

    fun onTeacherCustomPromptChange(value: String) {
        editTeacher { it.copy(customPrompt = value.take(200)) }
    }

    fun onTeacherPresetChange(presetId: String) {
        if (!_uiState.value.teacherLoaded) return
        val current = _uiState.value.teacher
        discardPendingAvatar(current.avatarImage)
        editTeacher { it.copy(avatarPreset = presetId, avatarImage = "") }
    }

    fun onTeacherAvatarPicked(uri: Uri) {
        if (_uiState.value.avatarImporting || _uiState.value.voiceDeleting || !_uiState.value.teacherLoaded) return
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
                            teacherNotice = ConnectionTestResult(true, "已选择新头像，会自动保存"),
                        )
                    }
                    scheduleTeacherAutoSave(delayMs = 0L)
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
        if (!_uiState.value.teacherLoaded) return
        val current = _uiState.value.teacher
        discardPendingAvatar(current.avatarImage)
        editTeacher { it.copy(avatarImage = "") }
    }

    fun onTeacherVoiceChange(voiceName: String) {
        editTeacher { it.copy(voiceName = voiceName) }
    }

    fun onTeacherRateChange(value: Float) {
        editTeacher { it.copy(voiceRate = value) }
    }

    fun onTeacherPitchChange(value: Float) {
        editTeacher { it.copy(voicePitch = value) }
    }

    fun onTeacherAutoSpeakChange(value: Boolean) {
        editTeacher { it.copy(autoSpeak = value) }
    }

    fun onTeacherVoiceModeChange(mode: String) {
        editTeacher(clearVoiceNotice = true) {
            it.copy(voiceMode = TeacherVoiceModes.normalize(mode))
        }
    }

    fun onFishKeyChange(value: String) {
        _uiState.update { it.copy(fishKeyInput = value, voiceNotice = null) }
    }

    fun onExternalKeyChange(value: String) {
        _uiState.update { it.copy(externalKeyInput = value, voiceNotice = null) }
    }

    fun onExternalTtsBaseUrlChange(value: String) {
        editTeacher { it.copy(externalTtsBaseUrl = value.take(2048)) }
    }

    fun onExternalTtsModelChange(value: String) {
        editTeacher { it.copy(externalTtsModel = value.take(200)) }
    }

    fun onExternalTtsVoiceChange(value: String) {
        editTeacher { it.copy(externalTtsVoice = value.take(200)) }
    }

    fun onExternalTtsFormatChange(format: String) {
        editTeacher { it.copy(externalTtsFormat = ExternalTtsFormats.normalize(format)) }
    }

    fun onCustomVoiceTitleChange(value: String) {
        editTeacher { it.copy(customVoiceTitle = value.take(40)) }
    }

    fun onCustomVoiceModelChange(model: String) {
        val normalized = if (model.trim() == FishAudioClient.MODEL_STANDARD) {
            FishAudioClient.MODEL_STANDARD
        } else {
            FishAudioClient.MODEL_FREE
        }
        editTeacher { it.copy(customVoiceModel = normalized) }
    }

    fun onVoiceSamplePicked(uri: Uri) {
        val state = _uiState.value
        if (state.voiceSampleImporting || state.voiceCloning || state.teacherSaving) return
        _uiState.update { it.copy(voiceSampleImporting = true, voiceNotice = null) }
        viewModelScope.launch {
            try {
                val sample = voiceSamples.import(uri)
                val old = _uiState.value.voiceSample
                if (old != null && old.path != sample.path) {
                    voiceSamples.delete(old.path)
                }
                _uiState.update { it.copy(voiceSample = sample, voiceSampleImporting = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        voiceSampleImporting = false,
                        voiceNotice = ConnectionTestResult(
                            false,
                            e.message ?: "读取录音失败",
                        ),
                    )
                }
            }
        }
    }

    fun onVoiceSampleCleared() {
        val sample = _uiState.value.voiceSample ?: return
        voiceSamples.delete(sample.path)
        _uiState.update { it.copy(voiceSample = null, voiceNotice = null) }
    }

    fun cloneCustomVoice() {
        val state = _uiState.value
        if (!state.teacherLoaded) return
        if (state.voiceCloning || state.voiceDeleting || state.voiceSampleImporting ||
            state.teacherSaving || state.avatarImporting
        ) return
        val sample = state.voiceSample
        if (sample == null) {
            _uiState.update {
                it.copy(voiceNotice = ConnectionTestResult(false, "请先选择一段参考录音"))
            }
            return
        }
        val title = state.teacher.customVoiceTitle.trim().ifBlank { "我的声音" }
        _uiState.update {
            it.copy(
                voiceCloning = true,
                voiceNotice = null,
                teacherNotice = null,
                teacher = it.teacher.copy(customVoiceTitle = title),
            )
        }
        val typedKey = state.fishKeyInput.trim().takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            val key = typedKey ?: readStoredFishKeyOrNull()
            if (key.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        voiceCloning = false,
                        voiceNotice = ConnectionTestResult(false, "请先填写 Fish Audio API Key"),
                    )
                }
                return@launch
            }
            try {
                val cloned = fishClient.cloneVoice(
                    apiKey = key,
                    title = title,
                    audioFile = File(sample.path),
                    mimeType = sample.mimeType,
                )
                val draft = state.teacher.copy(
                    voiceMode = TeacherVoiceModes.CUSTOM,
                    customVoiceId = cloned.id,
                    customVoiceTitle = title,
                ).normalized()
                // Publish the new voice ID before writing it, so a pending
                // background save can only write this draft, never an older one.
                _uiState.update { it.copy(teacher = draft) }
                var saveError: Exception? = null
                try {
                    persistTeacherProfile(draft, typedKey)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    saveError = e
                }
                voiceSamples.delete(sample.path)
                _uiState.update { current ->
                    val saved = saveError == null
                    current.copy(
                        teacher = draft,
                        voiceSample = if (current.voiceSample?.path == sample.path) null else current.voiceSample,
                        voiceCloning = false,
                        fishKeyInput = if (saved) "" else current.fishKeyInput,
                        hasFishKey = current.hasFishKey || (saved && typedKey != null),
                        teacherNotice = null,
                        voiceNotice = if (saved) {
                            ConnectionTestResult(
                                true,
                                if (cloned.state == "trained") {
                                    "音色克隆完成并已启用"
                                } else {
                                    "音色克隆已提交，可能仍在处理中；稍后可试听"
                                },
                                "音色 ID：${cloned.id}",
                            )
                        } else {
                            ConnectionTestResult(
                                false,
                                "音色克隆成功，但自动保存失败，请点“保存老师设置”重试",
                                saveError?.message,
                            )
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        voiceCloning = false,
                        voiceNotice = ConnectionTestResult(
                            false,
                            e.message ?: "克隆失败，请稍后重试",
                            (e as? VoiceServiceException)?.detail,
                        ),
                    )
                }
            }
        }
    }

    fun saveTeacher() {
        val state = _uiState.value
        if (!state.teacherLoaded) return
        if (state.teacherSaving || state.voiceCloning || state.voiceDeleting ||
            state.voiceSampleImporting || state.avatarImporting
        ) return
        val draft = state.teacher.normalized()
        val typedKey = state.fishKeyInput.trim().takeIf { it.isNotEmpty() }
        val typedExternalKey = state.externalKeyInput.trim().takeIf { it.isNotEmpty() }
        _uiState.update { it.copy(teacherSaving = true, teacherNotice = null) }
        viewModelScope.launch {
            val savedKey = readStoredFishKeyOrNull()
            if (draft.usesCustomVoice && draft.customVoiceId.isBlank()) {
                _uiState.update {
                    it.copy(
                        teacherSaving = false,
                        teacherNotice = ConnectionTestResult(
                            false,
                            "请先克隆一个自定义音色，或切回手机语音",
                        ),
                    )
                }
                return@launch
            }
            if (draft.usesCustomVoice && typedKey == null && savedKey.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        teacherSaving = false,
                        teacherNotice = ConnectionTestResult(
                            false,
                            "自定义音色需要 Fish Audio API Key",
                        ),
                    )
                }
                return@launch
            }
            if (draft.usesExternalVoice) {
                val endpointError = ExternalTtsEndpoint.validationError(draft.externalTtsBaseUrl)
                if (endpointError != null) {
                    _uiState.update {
                        it.copy(
                            teacherSaving = false,
                            teacherNotice = ConnectionTestResult(false, endpointError),
                        )
                    }
                    return@launch
                }
            }
            try {
                val saved = persistTeacherProfile(draft, typedKey, typedExternalKey)
                _uiState.update {
                    it.copy(
                        teacher = saved,
                        teacherSaving = false,
                        fishKeyInput = "",
                        externalKeyInput = "",
                        hasFishKey = it.hasFishKey || typedKey != null,
                        hasExternalKey = it.hasExternalKey || typedExternalKey != null,
                        voiceNotice = null,
                        teacherNotice = ConnectionTestResult(true, "老师设置已保存"),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        teacherSaving = false,
                        teacherNotice = ConnectionTestResult(false, "保存失败", e.message),
                    )
                }
            }
        }
    }

    fun clearFishKey() {
        if (_uiState.value.voiceCloning || _uiState.value.voiceDeleting) return
        viewModelScope.launch {
            try {
                voiceKeyStore.clear()
                _uiState.update {
                    it.copy(
                        fishKeyInput = "",
                        hasFishKey = false,
                        voiceNotice = ConnectionTestResult(
                            true,
                            "已清除 Fish Audio API Key；自定义音色会暂时无法朗读，请填写新 Key 或切回手机语音",
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        voiceNotice = ConnectionTestResult(
                            false,
                            "清除 Fish Audio API Key 失败",
                            e.message,
                        ),
                    )
                }
            }
        }
    }

    fun clearExternalTtsKey() {
        if (_uiState.value.voiceCloning || _uiState.value.voiceDeleting || _uiState.value.teacherSaving) return
        viewModelScope.launch {
            try {
                externalKeyStore.clear()
                _uiState.update {
                    it.copy(
                        externalKeyInput = "",
                        hasExternalKey = false,
                        voiceNotice = ConnectionTestResult(
                            true,
                            "已清除通用 TTS API Key；如果服务需要鉴权，请重新填写或切换语音",
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        voiceNotice = ConnectionTestResult(
                            false,
                            "清除通用 TTS API Key 失败",
                            e.message,
                        ),
                    )
                }
            }
        }
    }

    fun deleteCustomVoice() {
        val state = _uiState.value
        if (!state.teacherLoaded || state.voiceDeleting || state.voiceCloning ||
            state.teacherSaving || state.voiceSampleImporting || state.avatarImporting
        ) return
        val voiceId = state.teacher.customVoiceId.trim()
        if (voiceId.isEmpty()) return
        val typedKey = state.fishKeyInput.trim().takeIf { it.isNotEmpty() }
        teacherAutoSaveJob?.cancel()
        _uiState.update { it.copy(voiceDeleting = true, voiceNotice = null, teacherNotice = null) }
        viewModelScope.launch {
            var remoteDeleted = false
            try {
                val key = typedKey ?: readStoredFishKeyOrNull()
                if (!key.isNullOrBlank()) {
                    fishClient.deleteVoice(key, voiceId)
                    remoteDeleted = true
                }
                val previous = _uiState.value.teacher
                val target = TeacherConfigDeletion.deleteCustomVoice(previous)
                _uiState.update { it.copy(teacher = target) }
                try {
                    persistTeacherProfile(target, fishApiKey = null)
                    _uiState.update {
                        it.copy(
                            voiceDeleting = false,
                            teacherNotice = null,
                            voiceNotice = ConnectionTestResult(
                                true,
                                if (remoteDeleted) {
                                    "已删除自定义音色并切换回手机语音"
                                } else {
                                    "已删除本机保存的自定义音色并切换回手机语音；Fish Audio 账户中的音色模型未删除（没有可用的 API Key）"
                                },
                            ),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            teacher = previous,
                            voiceDeleting = false,
                            voiceNotice = ConnectionTestResult(
                                false,
                                if (remoteDeleted) {
                                    "Fish Audio 音色已删除，但本机设置保存失败，请重试"
                                } else {
                                    "删除自定义音色失败，请重试"
                                },
                                e.message,
                            ),
                        )
                    }
                    scheduleTeacherAutoSave()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        voiceDeleting = false,
                        voiceNotice = ConnectionTestResult(
                            false,
                            "删除自定义音色失败，本机保存的音色未改动",
                            (e as? VoiceServiceException)?.detail ?: e.message,
                        ),
                    )
                }
                scheduleTeacherAutoSave()
            }
        }
    }

    fun deleteExternalTtsConfig() {
        val state = _uiState.value
        if (!state.teacherLoaded || state.voiceDeleting || state.voiceCloning ||
            state.teacherSaving || state.voiceSampleImporting || state.avatarImporting
        ) return
        val hasConfig = state.teacher.externalTtsBaseUrl.isNotBlank() ||
            state.teacher.externalTtsModel.isNotBlank() ||
            state.teacher.externalTtsVoice.isNotBlank() ||
            state.teacher.externalTtsFormat != TeacherDefaults.EXTERNAL_TTS_FORMAT ||
            state.teacher.usesExternalVoice ||
            state.hasExternalKey || state.externalKeyInput.isNotBlank()
        if (!hasConfig) return
        teacherAutoSaveJob?.cancel()
        _uiState.update { it.copy(voiceDeleting = true, voiceNotice = null, teacherNotice = null) }
        viewModelScope.launch {
            try {
                externalKeyStore.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        voiceDeleting = false,
                        voiceNotice = ConnectionTestResult(false, "删除通用 TTS 配置失败", e.message),
                    )
                }
                scheduleTeacherAutoSave()
                return@launch
            }
            val previous = _uiState.value.teacher
            val target = TeacherConfigDeletion.deleteExternalVoice(previous)
            _uiState.update {
                it.copy(
                    teacher = target,
                    externalKeyInput = "",
                    hasExternalKey = false,
                )
            }
            try {
                val saved = persistTeacherProfile(target, fishApiKey = null)
                _uiState.update {
                    it.copy(
                        teacher = saved,
                        voiceDeleting = false,
                        teacherNotice = null,
                        voiceNotice = ConnectionTestResult(
                            true,
                            "已删除通用 TTS 配置和保存的 API Key，并切换回手机语音",
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        teacher = previous,
                        voiceDeleting = false,
                        voiceNotice = ConnectionTestResult(
                            false,
                            "API Key 已清除，但删除通用 TTS 配置失败，请重试",
                            e.message,
                        ),
                    )
                }
                scheduleTeacherAutoSave()
            }
        }
    }

    /** Persist pending teacher edits immediately, e.g. when the app goes to background. */
    fun flushTeacherSettings() {
        if (!_uiState.value.teacherLoaded) return
        scheduleTeacherAutoSave(delayMs = 0L)
    }

    private fun editTeacher(
        clearVoiceNotice: Boolean = false,
        transform: (TeacherProfile) -> TeacherProfile,
    ) {
        if (!_uiState.value.teacherLoaded) return
        _uiState.update { state ->
            state.copy(
                teacher = transform(state.teacher),
                teacherNotice = null,
                voiceNotice = if (clearVoiceNotice) null else state.voiceNotice,
            )
        }
        scheduleTeacherAutoSave()
    }

    private fun scheduleTeacherAutoSave(delayMs: Long = TEACHER_AUTO_SAVE_DELAY_MS) {
        if (!_uiState.value.teacherLoaded) return
        teacherAutoSaveJob?.cancel()
        teacherAutoSaveJob = teacherAutoSaveScope.launch {
            if (delayMs > 0L) delay(delayMs)
            autoSaveTeacher()
        }
    }

    private suspend fun autoSaveTeacher() {
        try {
            teacherWriteMutex.withLock {
                val state = _uiState.value
                if (!state.teacherLoaded) return@withLock
                val target = TeacherAutoSave.prepare(
                    draft = state.teacher,
                    persisted = persistedTeacher,
                    hasFishKey = state.hasFishKey,
                )
                if (target == persistedTeacher) return@withLock
                persistTeacherProfileLocked(target, fishApiKey = null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { current ->
                if (!current.teacherLoaded) {
                    current
                } else {
                    current.copy(
                        teacherNotice = ConnectionTestResult(
                            false,
                            "自动保存失败，请点“保存老师设置”重试",
                            e.message,
                        ),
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

    private suspend fun persistTeacherProfile(
        profile: TeacherProfile,
        fishApiKey: String?,
        externalTtsApiKey: String? = null,
    ): TeacherProfile = teacherWriteMutex.withLock {
        persistTeacherProfileLocked(profile, fishApiKey, externalTtsApiKey)
    }

    private suspend fun persistTeacherProfileLocked(
        profile: TeacherProfile,
        fishApiKey: String?,
        externalTtsApiKey: String? = null,
    ): TeacherProfile = withContext(NonCancellable) {
        val clean = profile.normalized()
        if (fishApiKey != null) {
            voiceKeyStore.save(fishApiKey)
        }
        if (externalTtsApiKey != null) {
            externalKeyStore.save(externalTtsApiKey)
        }
        teacherStore.save(clean)
        val previousAvatar = persistedTeacher.avatarImage
        if (previousAvatar.isNotBlank() && previousAvatar != clean.avatarImage) {
            avatarStore.delete(previousAvatar)
        }
        persistedTeacher = clean
        persistedTeacherState.value = clean
        clean
    }

    private suspend fun readStoredFishKeyOrNull(): String? =
        try {
            voiceKeyStore.readApiKey()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    override fun onCleared() {
        val current = _uiState.value
        if (current.teacherLoaded) {
            // A pending avatar may be part of this final write, so do not
            // delete it here; persistTeacherProfileLocked removes replaced
            // avatars after the new profile is safely stored.
            flushTeacherSettings()
        }
        current.voiceSample?.let { voiceSamples.delete(it.path) }
        super.onCleared()
    }

    private companion object {
        const val TEACHER_AUTO_SAVE_DELAY_MS = 350L
    }
}
