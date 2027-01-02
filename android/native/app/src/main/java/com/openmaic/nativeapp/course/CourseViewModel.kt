package com.openmaic.nativeapp.course

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmaic.nativeapp.data.AppDatabase
import com.openmaic.nativeapp.data.ClassroomMessageEntity
import com.openmaic.nativeapp.data.CourseRepository
import com.openmaic.nativeapp.data.CourseSummary
import com.openmaic.nativeapp.data.CourseWithChapters
import com.openmaic.nativeapp.provider.ChatMessage
import com.openmaic.nativeapp.provider.OpenAiCompatibleClient
import com.openmaic.nativeapp.provider.ProviderRequestException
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

data class ClassroomState(
    val chapterIndex: Int = 0,
    val messages: List<ClassroomMessageEntity> = emptyList(),
    val streaming: String = "",
    val busy: Boolean = false,
    val error: String? = null,
)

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
    val classroom: ClassroomState? = null,
) {
    companion object {
        val LEVELS = listOf("基础", "进阶", "挑战")
    }
}

class CourseViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = CourseRepository(AppDatabase.getInstance(app))
    private val providerStore = ProviderSettingsStore(app)
    private val generator = CourseGenerator()
    private val chatClient = OpenAiCompatibleClient()

    private val _uiState = MutableStateFlow(CourseUiState())
    val uiState: StateFlow<CourseUiState> = _uiState.asStateFlow()

    private var detailJob: Job? = null
    private var generationJob: Job? = null
    private var classroomJob: Job? = null
    private var streamJob: Job? = null
    private var autoStartKey: String? = null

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
        closeClassroomJobs()
        _uiState.update { it.copy(selectedCourse = null, classroom = null) }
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

    fun openClassroom() {
        val course = _uiState.value.selectedCourse ?: return
        val chapters = course.chapters.sortedBy { it.orderIndex }
        if (chapters.isEmpty()) return
        val index = course.course.currentChapterIndex.coerceIn(0, chapters.size - 1)
        closeClassroomJobs()
        _uiState.update { it.copy(classroom = ClassroomState(chapterIndex = index)) }
        observeChapter(course, index)
    }

    fun closeClassroom() {
        closeClassroomJobs()
        _uiState.update { it.copy(classroom = null) }
    }

    fun goToChapter(delta: Int) {
        val course = _uiState.value.selectedCourse ?: return
        val classroom = _uiState.value.classroom ?: return
        if (classroom.busy) return
        val chapters = course.chapters.sortedBy { it.orderIndex }
        val next = (classroom.chapterIndex + delta).coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
        if (next == classroom.chapterIndex) return
        closeClassroomJobs()
        _uiState.update { it.copy(classroom = ClassroomState(chapterIndex = next)) }
        viewModelScope.launch {
            runCatching { repository.setCurrentChapter(course.course.id, next) }
        }
        observeChapter(course, next)
    }

    fun retryClassroom() {
        val course = _uiState.value.selectedCourse ?: return
        val classroom = _uiState.value.classroom ?: return
        if (classroom.busy) return
        val chapterIndex = classroom.chapterIndex
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val history = runCatching {
                repository.getMessages(course.course.id, chapterIndex)
            }.getOrDefault(emptyList())
            runTurn(course, chapterIndex, opening = history.isEmpty())
        }
    }

    fun sendAnswer(text: String) {
        val answer = text.trim()
        if (answer.isEmpty()) return
        val course = _uiState.value.selectedCourse ?: return
        val classroom = _uiState.value.classroom ?: return
        if (classroom.busy) return
        val chapterIndex = classroom.chapterIndex
        streamJob?.cancel()
        _uiState.update { state ->
            val c = state.classroom
            if (c == null || c.chapterIndex != chapterIndex) state
            else state.copy(classroom = c.copy(busy = true, error = null, streaming = ""))
        }
        streamJob = viewModelScope.launch {
            try {
                repository.appendMessage(course.course.id, chapterIndex, "user", answer)
                runTurn(course, chapterIndex, opening = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    val c = state.classroom
                    if (c == null || c.chapterIndex != chapterIndex) state
                    else state.copy(
                        classroom = c.copy(
                            busy = false,
                            streaming = "",
                            error = e.message ?: "发送失败，请重试",
                        ),
                    )
                }
            }
        }
    }

    private fun closeClassroomJobs() {
        classroomJob?.cancel()
        classroomJob = null
        streamJob?.cancel()
        streamJob = null
        autoStartKey = null
    }

    private fun observeChapter(course: CourseWithChapters, chapterIndex: Int) {
        classroomJob?.cancel()
        val courseId = course.course.id
        val key = "$courseId:$chapterIndex"
        classroomJob = viewModelScope.launch {
            repository.observeMessages(courseId, chapterIndex).collect { messages ->
                val state = _uiState.value
                if (state.classroom?.chapterIndex != chapterIndex) return@collect
                _uiState.update { s ->
                    val c = s.classroom
                    if (c == null || c.chapterIndex != chapterIndex) s
                    else s.copy(classroom = c.copy(messages = messages))
                }
                val current = _uiState.value.classroom ?: return@collect
                if (messages.isEmpty() && !current.busy && autoStartKey != key) {
                    autoStartKey = key
                    _uiState.update { s ->
                        val c = s.classroom
                        if (c == null || c.chapterIndex != chapterIndex) s
                        else s.copy(classroom = c.copy(busy = true, error = null))
                    }
                    streamJob = viewModelScope.launch {
                        runTurn(course, chapterIndex, opening = true)
                    }
                }
            }
        }
    }

    private suspend fun runTurn(course: CourseWithChapters, chapterIndex: Int, opening: Boolean) {
        val chapters = course.chapters.sortedBy { it.orderIndex }
        val chapter = chapters.getOrNull(chapterIndex) ?: return
        val courseId = course.course.id
        _uiState.update { state ->
            val c = state.classroom
            if (c == null || c.chapterIndex != chapterIndex) state
            else state.copy(classroom = c.copy(busy = true, error = null, streaming = ""))
        }
        try {
            val stored = providerStore.settings.first()
            val apiKey = providerStore.readApiKey()
            if (stored.baseUrl.isBlank() || stored.model.isBlank() || apiKey.isNullOrBlank()) {
                throw ProviderRequestException("请先在「设置」里配置 Base URL、模型名称和 API Key")
            }
            val history = if (opening) emptyList() else repository.getMessages(courseId, chapterIndex)
            val requestMessages = buildList {
                add(
                    ChatMessage(
                        "system",
                        ClassroomPrompt.system(course.course, chapter, chapterIndex, chapters.size),
                    ),
                )
                if (opening) {
                    add(ChatMessage("user", ClassroomPrompt.OPENING_INSTRUCTION))
                } else {
                    if (history.firstOrNull()?.role == "assistant") {
                        add(ChatMessage("user", ClassroomPrompt.OPENING_INSTRUCTION))
                    }
                    history.forEach { message ->
                        add(
                            ChatMessage(
                                if (message.role == "user") "user" else "assistant",
                                message.content,
                            ),
                        )
                    }
                }
            }
            val accumulated = StringBuilder()
            chatClient.chatCompletionStream(
                baseUrlInput = stored.baseUrl,
                model = stored.model,
                apiKey = apiKey,
                messages = requestMessages,
                temperature = 0.6,
            ).collect { delta ->
                accumulated.append(delta)
                val text = accumulated.toString()
                _uiState.update { state ->
                    val c = state.classroom
                    if (c == null || c.chapterIndex != chapterIndex) state
                    else state.copy(classroom = c.copy(streaming = text))
                }
            }
            val finalText = accumulated.toString().trim()
            if (finalText.isEmpty()) throw ProviderRequestException("模型没有返回内容，请重试")
            repository.appendMessage(courseId, chapterIndex, "assistant", finalText)
            _uiState.update { state ->
                val c = state.classroom
                if (c == null || c.chapterIndex != chapterIndex) state
                else state.copy(classroom = c.copy(busy = false, streaming = "", error = null))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update { state ->
                val c = state.classroom
                if (c == null || c.chapterIndex != chapterIndex) state
                else state.copy(
                    classroom = c.copy(
                        busy = false,
                        streaming = "",
                        error = e.message ?: "生成失败，请稍后再试",
                    ),
                )
            }
        }
    }
}
