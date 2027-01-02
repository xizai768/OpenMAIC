package com.openmaic.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.course.ExerciseItem
import com.openmaic.nativeapp.course.PracticeState
import com.openmaic.nativeapp.data.CourseWithChapters
import com.openmaic.nativeapp.data.ExerciseEntity

@Composable
fun PracticeScreen(
    course: CourseWithChapters,
    practice: PracticeState,
    onBack: () -> Unit,
    onGenerate: () -> Unit,
    onNext: () -> Unit,
    onSubmitChoice: (ExerciseEntity, Int) -> Unit,
    onSubmitShort: (ExerciseEntity, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chapters = remember(course) { course.chapters.sortedBy { it.orderIndex } }
    val chapter = chapters.getOrNull(practice.chapterIndex)
    val exercises = practice.exercises
    val currentIndex = practice.currentIndex
    val current = exercises.getOrNull(currentIndex)
    val finished = exercises.isNotEmpty() && currentIndex >= exercises.size
    val correctCount = exercises.count { it.correct == true }

    Column(modifier = modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Ink)
            }
            Column(Modifier.weight(1f)) {
                Text("练习", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 18.sp)
                Text(course.course.title, color = Muted, fontSize = 12.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "第 ${practice.chapterIndex + 1} / ${chapters.size} 章",
            color = Accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            chapter?.title.orEmpty(),
            color = Ink,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        )
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            practice.generationError?.let { message ->
                ErrorCard(message = message, actionLabel = "重试", onAction = onGenerate)
                Spacer(Modifier.height(10.dp))
            }
            when {
                exercises.isEmpty() && practice.generating -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("正在生成练习题…", color = Muted)
                        }
                    }
                }

                exercises.isEmpty() -> {
                    Text(
                        "还没有练习题。点击下面的按钮，让 AI 根据本章内容出 3 道题。",
                        color = Muted,
                        lineHeight = 21.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onGenerate,
                        enabled = !practice.generating,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (practice.generating) "正在出题…" else "生成练习题")
                    }
                }

                finished -> {
                    Text("本组完成", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                    Spacer(Modifier.height(6.dp))
                    Text("答对 $correctCount / ${exercises.size} 题", color = Muted)
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        exercises.forEachIndexed { index, exercise ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White,
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (exercise.correct == true) "✓" else "✗",
                                        color = if (exercise.correct == true) Accent else Color(0xFFB3261E),
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "第 ${index + 1} 题 · ${exercise.question}",
                                        color = Ink,
                                        maxLines = 2,
                                        lineHeight = 20.sp,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onGenerate,
                        enabled = !practice.generating,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (practice.generating) "正在出题…" else "再练一组")
                    }
                }

                current != null -> {
                    Text(
                        "第 ${currentIndex + 1} / ${exercises.size} 题 · " +
                            if (current.type == ExerciseItem.TYPE_CHOICE) "选择题" else "简答题",
                        color = Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                    ) {
                        Text(
                            current.question,
                            modifier = Modifier.padding(16.dp),
                            color = Ink,
                            lineHeight = 23.sp,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (current.userAnswer == null) {
                        QuestionInput(
                            exercise = current,
                            grading = practice.grading,
                            onSubmitChoice = onSubmitChoice,
                            onSubmitShort = onSubmitShort,
                        )
                    } else {
                        FeedbackCard(current)
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onNext,
                            enabled = !practice.grading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (currentIndex == exercises.size - 1) "查看本组结果" else "下一题")
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    practice.gradingError?.let { message ->
                        Spacer(Modifier.height(8.dp))
                        Text(message, color = Color(0xFFB3261E), fontSize = 13.sp, lineHeight = 19.sp)
                    }
                    if (practice.grading) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("正在批改…", color = Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun QuestionInput(
    exercise: ExerciseEntity,
    grading: Boolean,
    onSubmitChoice: (ExerciseEntity, Int) -> Unit,
    onSubmitShort: (ExerciseEntity, String) -> Unit,
) {
    var selected by remember(exercise.id) { mutableStateOf<Int?>(null) }
    var text by remember(exercise.id) { mutableStateOf("") }
    if (exercise.type == ExerciseItem.TYPE_CHOICE) {
        exercise.options.forEachIndexed { index, option ->
            val isSelected = selected == index
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !grading) { selected = index },
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) Color(0xFFE7F1EF) else Color.White,
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${'A' + index}",
                        color = if (isSelected) Accent else Muted,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(option, color = Ink, lineHeight = 21.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = { selected?.let { onSubmitChoice(exercise, it) } },
            enabled = !grading && selected != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("提交答案")
        }
    } else {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("写下你的答案…") },
            enabled = !grading,
            maxLines = 6,
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { onSubmitShort(exercise, text) },
            enabled = !grading && text.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("提交答案")
        }
    }
}

@Composable
private fun FeedbackCard(exercise: ExerciseEntity) {
    val correct = exercise.correct == true
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (correct) Color(0xFFE7F1EF) else Color(0xFFFBEAEA),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                if (correct) "回答正确" else "回答有误",
                color = if (correct) Accent else Color(0xFFB3261E),
                fontWeight = FontWeight.SemiBold,
            )
            if (!exercise.feedback.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(exercise.feedback, color = Ink, lineHeight = 21.sp)
            }
            if (exercise.explanation.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("解析", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(exercise.explanation, color = Ink, lineHeight = 21.sp)
            }
            if (exercise.type == ExerciseItem.TYPE_SHORT && exercise.referenceAnswer.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("参考答案", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(exercise.referenceAnswer, color = Ink, lineHeight = 21.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "你的回答：${exercise.userAnswer.orEmpty()}",
                color = Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFFBEAEA),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(message, color = Color(0xFFB3261E), lineHeight = 21.sp)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(actionLabel, color = Accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
