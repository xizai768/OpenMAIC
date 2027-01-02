package com.openmaic.nativeapp.course

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmaic.nativeapp.data.AppDatabase
import com.openmaic.nativeapp.data.ClassroomMessageEntity
import com.openmaic.nativeapp.data.CourseRepository
import com.openmaic.nativeapp.data.CourseSummary
import com.openmaic.nativeapp.data.CourseWithChapters
import com.openmaic.nativeapp.data.ExerciseEntity
import com.openmaic.nativeapp.data.FavoriteMessageRow
import com.openmaic.nativeapp.data.NewMaterial
import com.openmaic.nativeapp.materials.MaterialExtractor
import com.openmaic.nativeapp.materials.MaterialKind
import com.openmaic.nativeapp.materials.MaterialParseException
import com.openmaic.nativeapp.materials.MaterialTypes
import com.openmaic.nativeapp.provider.ChatMessage
import com.openmaic.nativeapp.provider.OpenAiCompatibleClient
import com.openmaic.nativeapp.provider.ProviderRequestException
import com.openmaic.nativeapp.settings.ProviderSettingsStore
import com.openmaic.nativeapp.settings.TeacherSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ClassroomState(
    val chapterIndex: Int = 0,
    val messages: List<ClassroomMessageEntity> = emptyList(),
    val streaming: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val loaded: Boolean = false,
)

data class PracticeState(
    val chapterIndex: Int = 0,
    val exercises: List<ExerciseEntity> = emptyList(),
    val currentIndex: Int = 0,
    val generating: Boolean = false,
    val grading: Boolean = false,
    val generationError: String? = null,
    val gradingError: String? = null,
)

data class MaterialDraft(
    val id: String,
    val name: String,
    val kind: MaterialKind,
    val sizeBytes: Long,
    val extracting: Boolean = true,
    val text: String = "",
    val note: String = "",
    val error: String? = null,
) {
    val charCount: Int get() = text.length
}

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
    val practice: PracticeState? = null,
    val createMaterials: List<MaterialDraft> = emptyList(),
    val courseMaterialImporting: Boolean = false,
    val courseMaterialError: String? = null,
    val favoriteMessages: List<FavoriteMessageRow> = emptyList(),
    val favoriteError: String? = null,
    val deletingCourseId: String? = null,
    val courseDeleteError: String? = null,
) {
    companion object {
        val LEVELS = listOf("基础", "进阶", "挑战")
    }
}

class CourseViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = CourseRepository(AppDatabase.getInstance(app))
    private val providerStore = ProviderSettingsStore(app)
    private val teacherStore = TeacherSettingsStore(app)
    private val materialExtractor = MaterialExtractor(app)
    private val generator = CourseGenerator()
    private val chatClient = OpenAiCompatibleClient()
    private val exerciseGenerator = ExerciseGenerator(chatClient)
    private val answerGrader = AnswerGrader(chatClient)

    private val _uiState = MutableStateFlow(CourseUiState())
    val uiState: StateFlow<CourseUiState> = _uiState.asStateFlow()

    private var detailJob: Job? = null
    private var generationJob: Job? = null
    private var classroomJob: Job? = null
    private var streamJob: Job? = null
    private var autoStartKey: String? = null
    private var practiceJob: Job? = null
    private var practiceInitJob: Job? = null
    private var practiceGenJob: Job? = null
    private var practiceGradeJob: Job? = null
    private var createMaterialJob: Job? = null
    private var courseMaterialJob: Job? = null
    private var pendingFavoriteClassroom: Pair<String, Int>? = null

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
        viewModelScope.launch {
            repository.observeFavoriteMessages().collect { rows ->
                _uiState.update { it.copy(favoriteMessages = rows) }
            }
        }
    }

    fun openCreate() {
        _uiState.update { it.copy(creating = true, createError = null, courseDeleteError = null) }
    }

    fun closeCreate() {
        generationJob?.cancel()
        generationJob = null
        createMaterialJob?.cancel()
        createMaterialJob = null
        _uiState.update {
            it.copy(
                creating = false,
                generating = false,
                createError = null,
                createMaterials = emptyList(),
            )
        }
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

    fun importCreateMaterials(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.generating) return
        if (createMaterialJob?.isActive == true) return
        createMaterialJob = viewModelScope.launch {
            uris.forEachIndexed { index, uri ->
                val id = UUID.randomUUID().toString()
                val info = try {
                    materialExtractor.describe(uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update { state ->
                        state.copy(
                            createMaterials = state.createMaterials + MaterialDraft(
                                id = id,
                                name = "文件 ${index + 1}",
                                kind = MaterialKind.UNKNOWN,
                                sizeBytes = 0,
                                extracting = false,
                                error = e.message ?: "无法读取这个文件",
                            ),
                        )
                    }
                    return@forEachIndexed
                }
                val kind = MaterialTypes.detect(info.name, info.mime)
                _uiState.update { state ->
                    state.copy(
                        createMaterials = state.createMaterials + MaterialDraft(
                            id = id,
                            name = info.name,
                            kind = kind,
                            sizeBytes = info.sizeBytes,
                        ),
                    )
                }
                try {
                    val result = materialExtractor.extract(uri, info)
                    updateCreateMaterial(id) {
                        it.copy(
                            extracting = false,
                            text = result.text,
                            note = result.note,
                            error = null,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    updateCreateMaterial(id) {
                        it.copy(
                            extracting = false,
                            error = when (e) {
                                is MaterialParseException -> e.message ?: "导入失败"
                                else -> "导入失败，请重试"
                            },
                        )
                    }
                }
            }
        }
    }

    fun removeCreateMaterial(id: String) {
        if (_uiState.value.generating) return
        _uiState.update { state ->
            state.copy(createMaterials = state.createMaterials.filterNot { it.id == id })
        }
    }

    private fun updateCreateMaterial(id: String, transform: (MaterialDraft) -> MaterialDraft) {
        _uiState.update { state ->
            if (state.createMaterials.none { it.id == id }) return@update state
            state.copy(
                createMaterials = state.createMaterials.map { draft ->
                    if (draft.id == id) transform(draft) else draft
                },
            )
        }
    }

    fun openCourse(id: String) {
        detailJob?.cancel()
        _uiState.update { it.copy(courseDeleteError = null) }
        detailJob = viewModelScope.launch {
            repository.observeCourse(id).collect { course ->
                _uiState.update { it.copy(selectedCourse = course) }
                val pending = pendingFavoriteClassroom
                if (course != null && pending != null && pending.first == id) {
                    pendingFavoriteClassroom = null
                    openClassroomAt(pending.second)
                }
            }
        }
    }

    fun closeCourse() {
        detailJob?.cancel()
        detailJob = null
        pendingFavoriteClassroom = null
        courseMaterialJob?.cancel()
        courseMaterialJob = null
        closeClassroomJobs()
        closePracticeJobs()
        _uiState.update {
            it.copy(
                selectedCourse = null,
                classroom = null,
                practice = null,
                courseMaterialImporting = false,
                courseMaterialError = null,
                courseDeleteError = null,
            )
        }
    }

    fun openFavoriteMessage(courseId: String, chapterIndex: Int) {
        pendingFavoriteClassroom = courseId to chapterIndex
        viewModelScope.launch {
            runCatching { repository.setCurrentChapter(courseId, chapterIndex) }
            openCourse(courseId)
        }
    }

    fun toggleCourseFavorite(courseId: String, favorite: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setCourseFavorite(courseId, favorite) }
                .onSuccess { _uiState.update { it.copy(favoriteError = null) } }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(favoriteError = error.message ?: "收藏保存失败，请重试")
                    }
                }
        }
    }

    fun toggleMessageFavorite(messageId: String, favorite: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setMessageFavorite(messageId, favorite) }
                .onSuccess { _uiState.update { it.copy(favoriteError = null) } }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(favoriteError = error.message ?: "收藏保存失败，请重试")
                    }
                }
        }
    }

    fun deleteCourse(courseId: String) {
        if (_uiState.value.deletingCourseId != null) return
        val wasSelected = _uiState.value.selectedCourse?.course?.id == courseId
        _uiState.update { it.copy(deletingCourseId = courseId, courseDeleteError = null) }
        viewModelScope.launch {
            try {
                repository.deleteCourse(courseId)
                if (wasSelected) {
                    detailJob?.cancel()
                    detailJob = null
                    courseMaterialJob?.cancel()
                    courseMaterialJob = null
                    closeClassroomJobs()
                    closePracticeJobs()
                }
                _uiState.update { state ->
                    if (wasSelected || state.selectedCourse?.course?.id == courseId) {
                        state.copy(
                            selectedCourse = null,
                            classroom = null,
                            practice = null,
                            courseMaterialImporting = false,
                            courseMaterialError = null,
                            deletingCourseId = null,
                            courseDeleteError = null,
                        )
                    } else {
                        state.copy(
                            deletingCourseId = null,
                            courseDeleteError = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        deletingCourseId = null,
                        courseDeleteError = e.message ?: "删除课程失败，请重试",
                    )
                }
            }
        }
    }

    fun clearCourseDeleteError() {
        _uiState.update { state ->
            if (state.courseDeleteError == null) state else state.copy(courseDeleteError = null)
        }
    }

    fun importCourseMaterials(uris: List<Uri>) {
        val course = _uiState.value.selectedCourse ?: return
        if (uris.isEmpty() || courseMaterialJob?.isActive == true) return
        courseMaterialJob = viewModelScope.launch {
            _uiState.update {
                it.copy(courseMaterialImporting = true, courseMaterialError = null)
            }
            val failures = ArrayList<String>()
            try {
                uris.forEachIndexed { index, uri ->
                    val info = try {
                        materialExtractor.describe(uri)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failures.add("文件 ${index + 1}：${e.message ?: "无法读取"}")
                        return@forEachIndexed
                    }
                    try {
                        val result = materialExtractor.extract(uri, info)
                        repository.addMaterials(
                            course.course.id,
                            listOf(
                                NewMaterial(
                                    name = info.name,
                                    kind = MaterialTypes.detect(info.name, info.mime).name,
                                    sizeBytes = info.sizeBytes,
                                    text = result.text,
                                    note = result.note,
                                ),
                            ),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failures.add(
                            "「${info.name}」：${e.message ?: "导入失败"}",
                        )
                    }
                }
            } finally {
                _uiState.update {
                    it.copy(
                        courseMaterialImporting = false,
                        courseMaterialError = failures.takeIf { list -> list.isNotEmpty() }
                            ?.joinToString("\n"),
                    )
                }
            }
        }
    }

    fun deleteCourseMaterial(materialId: String) {
        viewModelScope.launch {
            runCatching { repository.deleteMaterial(materialId) }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(courseMaterialError = error.message ?: "删除材料失败")
                    }
                }
        }
    }

    fun generate() {
        val state = _uiState.value
        if (state.generating) return
        if (state.createMaterials.any { it.extracting }) {
            _uiState.update { it.copy(createError = "材料还在导入，请稍候再生成") }
            return
        }
        val topic = state.topic.trim()
        val usableMaterials = state.createMaterials.filter { it.error == null && it.text.isNotBlank() }
        if (topic.isEmpty() && usableMaterials.isEmpty()) {
            _uiState.update { it.copy(createError = "请先输入学习主题或导入学习材料") }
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
                    materials = usableMaterials.map {
                        MaterialContent(it.name, it.text, it.note)
                    },
                )
                val effectiveTopic = topic.ifEmpty { plan.title.trim() }
                val courseId = repository.savePlan(
                    topic = effectiveTopic,
                    goal = state.goal.trim(),
                    level = state.level,
                    plan = plan,
                    materials = usableMaterials.map {
                        NewMaterial(
                            name = it.name,
                            kind = it.kind.name,
                            sizeBytes = it.sizeBytes,
                            text = it.text,
                            note = it.note,
                        )
                    },
                )
                _uiState.update {
                    it.copy(
                        generating = false,
                        creating = false,
                        topic = "",
                        goal = "",
                        createError = null,
                        createMaterials = emptyList(),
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
        openClassroomAt(course.course.currentChapterIndex)
    }

    private fun openClassroomAt(requestedIndex: Int) {
        val course = _uiState.value.selectedCourse ?: return
        val chapters = course.chapters.sortedBy { it.orderIndex }
        if (chapters.isEmpty()) return
        val index = requestedIndex.coerceIn(0, chapters.size - 1)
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
                    else s.copy(classroom = c.copy(messages = messages, loaded = true))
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
            val teacher = teacherStore.settings.first()
            val materials = materialContents(courseId)
            val materialFocus = history.lastOrNull { it.role == "user" }?.content.orEmpty().take(1000)
            val requestMessages = buildList {
                add(
                    ChatMessage(
                        "system",
                        ClassroomPrompt.system(
                            course = course.course,
                            chapter = chapter,
                            chapterIndex = chapterIndex,
                            chapterCount = chapters.size,
                            teacher = teacher,
                            materials = materials,
                            materialFocus = materialFocus,
                        ),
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

    fun openPractice() {
        val course = _uiState.value.selectedCourse ?: return
        val chapters = course.chapters.sortedBy { it.orderIndex }
        if (chapters.isEmpty()) return
        val index = course.course.currentChapterIndex.coerceIn(0, chapters.size - 1)
        closePracticeJobs()
        _uiState.update { it.copy(practice = PracticeState(chapterIndex = index)) }
        observePractice(course, index)
    }

    fun closePractice() {
        closePracticeJobs()
        _uiState.update { it.copy(practice = null) }
    }

    fun regenerateExercises() {
        val course = _uiState.value.selectedCourse ?: return
        val practice = _uiState.value.practice ?: return
        generateExercises(course, practice.chapterIndex)
    }

    fun nextExercise() {
        val practice = _uiState.value.practice ?: return
        val current = practice.exercises.getOrNull(practice.currentIndex) ?: return
        if (current.userAnswer == null) return
        _uiState.update { state ->
            val p = state.practice
            if (p == null) state
            else state.copy(
                practice = p.copy(
                    currentIndex = (p.currentIndex + 1).coerceAtMost(p.exercises.size),
                    gradingError = null,
                ),
            )
        }
    }

    fun submitChoice(exercise: ExerciseEntity, selectedIndex: Int) {
        val practice = _uiState.value.practice ?: return
        if (practice.grading || exercise.userAnswer != null) return
        if (selectedIndex !in exercise.options.indices) return
        val correct = selectedIndex == exercise.answerIndex
        viewModelScope.launch {
            runCatching {
                repository.saveAnswer(
                    exerciseId = exercise.id,
                    userAnswer = exercise.options[selectedIndex],
                    correct = correct,
                    feedback = null,
                )
            }.onFailure { error ->
                _uiState.update { state ->
                    val p = state.practice
                    if (p == null) state
                    else state.copy(
                        practice = p.copy(gradingError = error.message ?: "保存答案失败"),
                    )
                }
            }
        }
    }

    fun submitShort(exercise: ExerciseEntity, answer: String) {
        val text = answer.trim()
        if (text.isEmpty()) return
        val practice = _uiState.value.practice ?: return
        if (practice.grading || exercise.userAnswer != null) return
        _uiState.update { state ->
            val p = state.practice
            if (p == null) state
            else state.copy(practice = p.copy(grading = true, gradingError = null))
        }
        practiceGradeJob?.cancel()
        practiceGradeJob = viewModelScope.launch {
            try {
                val stored = providerStore.settings.first()
                val apiKey = providerStore.readApiKey()
                if (stored.baseUrl.isBlank() || stored.model.isBlank() || apiKey.isNullOrBlank()) {
                    throw ProviderRequestException("请先在「设置」里配置 Base URL、模型名称和 API Key")
                }
                val grade = answerGrader.grade(
                    baseUrl = stored.baseUrl,
                    model = stored.model,
                    apiKey = apiKey,
                    question = exercise.question,
                    referenceAnswer = exercise.referenceAnswer,
                    learnerAnswer = text,
                )
                repository.saveAnswer(
                    exerciseId = exercise.id,
                    userAnswer = text,
                    correct = grade.correct,
                    feedback = grade.feedback.ifEmpty { null },
                )
                _uiState.update { state ->
                    val p = state.practice
                    if (p == null) state
                    else state.copy(practice = p.copy(grading = false, gradingError = null))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    val p = state.practice
                    if (p == null) state
                    else state.copy(
                        practice = p.copy(
                            grading = false,
                            gradingError = e.message ?: "批改失败，请重试",
                        ),
                    )
                }
            }
        }
    }

    private fun closePracticeJobs() {
        practiceJob?.cancel()
        practiceJob = null
        practiceInitJob?.cancel()
        practiceInitJob = null
        practiceGenJob?.cancel()
        practiceGenJob = null
        practiceGradeJob?.cancel()
        practiceGradeJob = null
    }

    private fun observePractice(course: CourseWithChapters, chapterIndex: Int) {
        practiceJob?.cancel()
        val courseId = course.course.id
        practiceJob = viewModelScope.launch {
            repository.observeExercises(courseId, chapterIndex).collect { list ->
                val state = _uiState.value
                val p = state.practice
                if (p == null || p.chapterIndex != chapterIndex) return@collect
                _uiState.update { s ->
                    val c = s.practice
                    if (c == null || c.chapterIndex != chapterIndex) s
                    else s.copy(practice = c.copy(exercises = list))
                }
            }
        }
        practiceInitJob?.cancel()
        practiceInitJob = viewModelScope.launch {
            val list = runCatching { repository.getExercises(courseId, chapterIndex) }
                .getOrDefault(emptyList())
            val state = _uiState.value
            val p = state.practice
            if (p == null || p.chapterIndex != chapterIndex) return@launch
            val firstUnanswered = list.indexOfFirst { it.userAnswer == null }
            _uiState.update { s ->
                val c = s.practice
                if (c == null || c.chapterIndex != chapterIndex) s
                else s.copy(
                    practice = c.copy(
                        exercises = list,
                        currentIndex = if (firstUnanswered < 0) list.size else firstUnanswered,
                    ),
                )
            }
            if (list.isEmpty()) {
                generateExercises(course, chapterIndex)
            }
        }
    }

    private fun generateExercises(course: CourseWithChapters, chapterIndex: Int) {
        val current = _uiState.value.practice ?: return
        if (current.chapterIndex != chapterIndex || current.generating) return
        _uiState.update { state ->
            val p = state.practice
            if (p == null || p.chapterIndex != chapterIndex) state
            else state.copy(practice = p.copy(generating = true, generationError = null))
        }
        practiceGenJob?.cancel()
        practiceGenJob = viewModelScope.launch {
            try {
                val chapters = course.chapters.sortedBy { it.orderIndex }
                val chapter = chapters.getOrNull(chapterIndex)
                    ?: throw ProviderRequestException("章节不存在，请返回课程重新进入")
                val stored = providerStore.settings.first()
                val apiKey = providerStore.readApiKey()
                if (stored.baseUrl.isBlank() || stored.model.isBlank() || apiKey.isNullOrBlank()) {
                    throw ProviderRequestException("请先在「设置」里配置 Base URL、模型名称和 API Key")
                }
                val items = exerciseGenerator.generate(
                    baseUrl = stored.baseUrl,
                    model = stored.model,
                    apiKey = apiKey,
                    course = course.course,
                    chapter = chapter,
                    chapterIndex = chapterIndex,
                    materials = materialContents(course.course.id),
                )
                repository.replaceExercises(course.course.id, chapterIndex, items)
                val list = repository.getExercises(course.course.id, chapterIndex)
                _uiState.update { state ->
                    val p = state.practice
                    if (p == null || p.chapterIndex != chapterIndex) state
                    else state.copy(
                        practice = p.copy(
                            exercises = list,
                            currentIndex = 0,
                            generating = false,
                            grading = false,
                            generationError = null,
                            gradingError = null,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    val p = state.practice
                    if (p == null || p.chapterIndex != chapterIndex) state
                    else state.copy(
                        practice = p.copy(
                            generating = false,
                            generationError = e.message ?: "出题失败，请稍后再试",
                        ),
                    )
                }
            }
        }
    }

    private suspend fun materialContents(courseId: String): List<MaterialContent> =
        repository.getMaterials(courseId)
            .map { MaterialContent(it.name, it.text, it.note) }
}
