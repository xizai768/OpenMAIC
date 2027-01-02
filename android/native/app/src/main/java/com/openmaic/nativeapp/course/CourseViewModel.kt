package com.openmaic.nativeapp.course

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmaic.nativeapp.data.AppDatabase
import com.openmaic.nativeapp.data.CourseRepository
import com.openmaic.nativeapp.data.CourseSummary
import com.openmaic.nativeapp.data.CourseWithChapters
import com.openmaic.nativeapp.settings.ProviderSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CourseUiState(
    val courses: List<CourseSummary> = emptyList(),
    val providerReady: Boolean = false,
    val creating: Boolean = false,
    val topic: String = "",
    val goal: String = "",
    val level: String = "基础",
    val generating: Boolean = false,
    val createError: String? = null,
    val selectedCourse: CourseWithChapters? = null,
) {
    companion object {
        val LEVELS = listOf("基础", "进阶", "挑战")
    }
}

class CourseViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = CourseRepository(AppDatabase.getInstance(app))
    private val providerStore = ProviderSettingsStore(app)
    private val generator = CourseGenerator()

    private val _uiState = MutableStateFlow(CourseUiState())
    val uiState: StateFlow<CourseUiState> = _uiState.asStateFlow()

    private var detailJob: Job? = null
    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeSummaries().collect { courses ->
                _uiState.update { it.copy(courses = courses) }
            }
        }
        viewModelScope.launch {
            providerStore.settings.collect { stored ->
                _uiState.update {
                    it.copy(
                        providerReady = stored.baseUrl.isNotBlank() &&
                            stored.model.isNotBlank() &&
                            stored.hasApiKey,
                    )
                }
            }
        }
    }

    fun openCreate() {
        _uiState.update { it.copy(creating = true, createError = null) }
    }

    fun closeCreate() {
        generationJob?.cancel()
        generationJob = null
        _uiState.update { it.copy(creating = false, generating = false, createError = null) }
    }

    fun onTopicChange(value: String) {
        _uiState.update { it.copy(topic = value, createError = null) }
    }

    fun onGoalChange(value: String) {
        _uiState.update { it.copy(goal = value, createError = null) }
    }

    fun onLevelChange(value: String) {
        _uiState.update { it.copy(level = value) }
    }

    fun openCourse(id: String) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            repository.observeCourse(id).collect { course ->
                _uiState.update { it.copy(selectedCourse = course) }
            }
        }
    }

    fun closeCourse() {
        detailJob?.cancel()
        detailJob = null
        _uiState.update { it.copy(selectedCourse = null) }
    }

    fun generate() {
        val state = _uiState.value
        if (state.generating) return
        val topic = state.topic.trim()
        if (topic.isEmpty()) {
            _uiState.update { it.copy(createError = "请先输入学习主题或问题") }
            return
        }
        _uiState.update { it.copy(generating = true, createError = null) }
        generationJob = viewModelScope.launch {
            try {
                val stored = providerStore.settings.first()
                val apiKey = providerStore.readApiKey()
                if (stored.baseUrl.isBlank() || stored.model.isBlank() || apiKey.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(
                            generating = false,
                            createError = "请先在「设置」里配置 Base URL、模型名称和 API Key",
                        )
                    }
                    return@launch
                }
                val plan = generator.generate(
                    baseUrl = stored.baseUrl,
                    model = stored.model,
                    apiKey = apiKey,
                    topic = topic,
                    goal = state.goal.trim(),
                    level = state.level,
                )
                val courseId = repository.savePlan(topic, state.goal.trim(), state.level, plan)
                _uiState.update {
                    it.copy(
                        generating = false,
                        creating = false,
                        topic = "",
                        goal = "",
                        createError = null,
                    )
                }
                openCourse(courseId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        generating = false,
                        createError = e.message ?: "课程生成失败，请稍后再试",
                    )
                }
            }
        }
    }
}
