package com.openmaic.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openmaic.nativeapp.course.CourseViewModel
import com.openmaic.nativeapp.settings.SettingsViewModel
import com.openmaic.nativeapp.ui.Accent
import com.openmaic.nativeapp.ui.AccentSoft
import com.openmaic.nativeapp.ui.Canvas
import com.openmaic.nativeapp.ui.CardSurface
import com.openmaic.nativeapp.ui.ClassroomScreen
import com.openmaic.nativeapp.ui.CourseDetailScreen
import com.openmaic.nativeapp.ui.CreateCourseScreen
import com.openmaic.nativeapp.ui.FavoritesScreen
import com.openmaic.nativeapp.ui.HomeScreen
import com.openmaic.nativeapp.ui.LibraryScreen
import com.openmaic.nativeapp.ui.Muted
import com.openmaic.nativeapp.ui.OpenMaicTheme
import com.openmaic.nativeapp.ui.PracticeScreen
import com.openmaic.nativeapp.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OpenMaicApp()
        }
    }
}

@Composable
private fun OpenMaicApp() {
    var selected by remember { mutableIntStateOf(0) }
    val settingsViewModel: SettingsViewModel = viewModel()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val activeTeacher by settingsViewModel.activeTeacher.collectAsStateWithLifecycle()
    OpenMaicTheme(themeMode = settingsState.themeMode) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settingsViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                settingsViewModel.flushTeacherSettings()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val courseViewModel: CourseViewModel = viewModel()
    val courseState by courseViewModel.uiState.collectAsStateWithLifecycle()
    val tabs = listOf("学习", "课程", "收藏", "设置")
    val showingCourse = courseState.selectedCourse != null
    val showingClassroom = showingCourse && courseState.classroom != null
    val showingPractice = showingCourse && courseState.practice != null
    val showingCreate = selected == 0 && courseState.creating && !showingCourse

    BackHandler(enabled = showingPractice || showingClassroom || showingCourse || showingCreate) {
        when {
            showingPractice -> courseViewModel.closePractice()
            showingClassroom -> courseViewModel.closeClassroom()
            showingCourse -> courseViewModel.closeCourse()
            else -> courseViewModel.closeCreate()
        }
    }

    Scaffold(
        containerColor = Canvas,
        bottomBar = {
            NavigationBar(containerColor = CardSurface) {
                tabs.forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = selected == index,
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = AccentSoft,
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted,
                        ),
                        onClick = {
                            if (selected != index) courseViewModel.clearCourseDeleteError()
                            if (showingCourse) courseViewModel.closeCourse()
                            if (index != 0) courseViewModel.closeCreate()
                            if (selected == 3 && index != 3) {
                                settingsViewModel.flushTeacherSettings()
                            }
                            selected = index
                        },
                        icon = {
                            Icon(
                                imageVector = when (index) {
                                    0 -> Icons.Default.AutoAwesome
                                    1 -> Icons.Default.Book
                                    2 -> Icons.Default.Star
                                    else -> Icons.Default.Settings
                                },
                                contentDescription = label,
                            )
                        },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 22.dp),
        ) {
            Spacer(Modifier.height(26.dp))
            Text(
                "OPENMAIC",
                color = Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(8.dp))
            when {
                showingPractice -> PracticeScreen(
                    course = courseState.selectedCourse!!,
                    practice = courseState.practice!!,
                    onBack = courseViewModel::closePractice,
                    onGenerate = courseViewModel::regenerateExercises,
                    onNext = courseViewModel::nextExercise,
                    onSubmitChoice = courseViewModel::submitChoice,
                    onSubmitShort = courseViewModel::submitShort,
                )

                showingClassroom -> ClassroomScreen(
                    course = courseState.selectedCourse!!,
                    classroom = courseState.classroom!!,
                    teacher = activeTeacher,
                    onBack = courseViewModel::closeClassroom,
                    onSend = courseViewModel::sendAnswer,
                    onRetry = courseViewModel::retryClassroom,
                    onPreviousChapter = { courseViewModel.goToChapter(-1) },
                    onNextChapter = { courseViewModel.goToChapter(1) },
                    onToggleFavorite = courseViewModel::toggleMessageFavorite,
                )

                showingCourse -> CourseDetailScreen(
                    course = courseState.selectedCourse!!,
                    importingMaterials = courseState.courseMaterialImporting,
                    materialError = courseState.courseMaterialError,
                    onBack = courseViewModel::closeCourse,
                    onStartClassroom = courseViewModel::openClassroom,
                    onStartPractice = courseViewModel::openPractice,
                    onToggleFavorite = { favorite ->
                        courseViewModel.toggleCourseFavorite(
                            courseState.selectedCourse!!.course.id,
                            favorite,
                        )
                    },
                    onImportMaterials = courseViewModel::importCourseMaterials,
                    onDeleteMaterial = courseViewModel::deleteCourseMaterial,
                    deletingCourse = courseState.deletingCourseId == courseState.selectedCourse!!.course.id,
                    deleteError = courseState.courseDeleteError,
                    onDeleteCourse = {
                        courseViewModel.deleteCourse(courseState.selectedCourse!!.course.id)
                    },
                )

                showingCreate -> CreateCourseScreen(
                    topic = courseState.topic,
                    goal = courseState.goal,
                    level = courseState.level,
                    generating = courseState.generating,
                    providerReady = courseState.providerReady,
                    error = courseState.createError,
                    materials = courseState.createMaterials,
                    onTopicChange = courseViewModel::onTopicChange,
                    onGoalChange = courseViewModel::onGoalChange,
                    onLevelChange = courseViewModel::onLevelChange,
                    onImportMaterials = courseViewModel::importCreateMaterials,
                    onRemoveMaterial = courseViewModel::removeCreateMaterial,
                    onGenerate = courseViewModel::generate,
                    onCancel = courseViewModel::closeCreate,
                    onGoSettings = {
                        courseViewModel.closeCreate()
                        selected = 3
                    },
                )

                selected == 0 -> HomeScreen(
                    courses = courseState.courses.take(3),
                    providerReady = courseState.providerReady,
                    teacherName = settingsState.teacher.displayName,
                    teacherAvatarPreset = settingsState.teacher.avatarPreset,
                    teacherAvatarImage = settingsState.teacher.avatarImage,
                    onCreateClick = courseViewModel::openCreate,
                    onCourseClick = courseViewModel::openCourse,
                    onToggleFavorite = courseViewModel::toggleCourseFavorite,
                    onGoSettings = { selected = 3 },
                    deletingCourseId = courseState.deletingCourseId,
                    deleteError = courseState.courseDeleteError,
                    onDeleteCourse = courseViewModel::deleteCourse,
                )

                selected == 1 -> LibraryScreen(
                    courses = courseState.courses,
                    onCourseClick = courseViewModel::openCourse,
                    onToggleFavorite = courseViewModel::toggleCourseFavorite,
                    deletingCourseId = courseState.deletingCourseId,
                    deleteError = courseState.courseDeleteError,
                    onDeleteCourse = courseViewModel::deleteCourse,
                )

                selected == 2 -> FavoritesScreen(
                    courses = courseState.courses,
                    messages = courseState.favoriteMessages,
                    error = courseState.favoriteError,
                    onCourseClick = courseViewModel::openCourse,
                    onOpenMessage = courseViewModel::openFavoriteMessage,
                    onToggleCourseFavorite = courseViewModel::toggleCourseFavorite,
                    onToggleMessageFavorite = courseViewModel::toggleMessageFavorite,
                    deletingCourseId = courseState.deletingCourseId,
                    deleteError = courseState.courseDeleteError,
                    onDeleteCourse = courseViewModel::deleteCourse,
                )

                else -> SettingsScreen(
                    uiState = settingsState,
                    onBaseUrlChange = settingsViewModel::onBaseUrlChange,
                    onModelChange = settingsViewModel::onModelChange,
                    onApiKeyChange = settingsViewModel::onApiKeyChange,
                    onSave = settingsViewModel::save,
                    onTest = settingsViewModel::testConnection,
                    onClearApiKey = settingsViewModel::clearApiKey,
                    onTeacherNameChange = settingsViewModel::onTeacherNameChange,
                    onTeacherStyleChange = settingsViewModel::onTeacherStyleChange,
                    onTeacherCustomPromptChange = settingsViewModel::onTeacherCustomPromptChange,
                    onTeacherPresetChange = settingsViewModel::onTeacherPresetChange,
                    onTeacherAvatarPicked = settingsViewModel::onTeacherAvatarPicked,
                    onTeacherCustomAvatarRemoved = settingsViewModel::onTeacherCustomAvatarRemoved,
                    onTeacherVoiceChange = settingsViewModel::onTeacherVoiceChange,
                    onTeacherRateChange = settingsViewModel::onTeacherRateChange,
                    onTeacherPitchChange = settingsViewModel::onTeacherPitchChange,
                    onTeacherAutoSpeakChange = settingsViewModel::onTeacherAutoSpeakChange,
                    onTeacherVoiceModeChange = settingsViewModel::onTeacherVoiceModeChange,
                    onFishKeyChange = settingsViewModel::onFishKeyChange,
                    onExternalTtsBaseUrlChange = settingsViewModel::onExternalTtsBaseUrlChange,
                    onExternalTtsModelChange = settingsViewModel::onExternalTtsModelChange,
                    onExternalTtsVoiceChange = settingsViewModel::onExternalTtsVoiceChange,
                    onExternalTtsFormatChange = settingsViewModel::onExternalTtsFormatChange,
                    onExternalKeyChange = settingsViewModel::onExternalKeyChange,
                    onClearExternalTtsKey = settingsViewModel::clearExternalTtsKey,
                    onCustomVoiceTitleChange = settingsViewModel::onCustomVoiceTitleChange,
                    onCustomVoiceModelChange = settingsViewModel::onCustomVoiceModelChange,
                    onExistingVoiceIdChange = settingsViewModel::onExistingVoiceIdChange,
                    onLoadExistingVoices = settingsViewModel::loadExistingVoices,
                    onUseExistingVoice = settingsViewModel::useExistingVoice,
                    onVoiceSamplePicked = settingsViewModel::onVoiceSamplePicked,
                    onVoiceSampleCleared = settingsViewModel::onVoiceSampleCleared,
                    onCloneVoice = settingsViewModel::cloneCustomVoice,
                    onClearFishKey = settingsViewModel::clearFishKey,
                    onSaveTeacher = settingsViewModel::saveTeacher,
                    onThemeModeChange = settingsViewModel::onThemeModeChange,
                )
            }
        }
    }
    }
}
