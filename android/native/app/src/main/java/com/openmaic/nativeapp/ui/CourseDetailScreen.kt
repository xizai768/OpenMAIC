package com.openmaic.nativeapp.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.data.CourseWithChapters

@Composable
fun CourseDetailScreen(
    course: CourseWithChapters,
    onBack: () -> Unit,
    onStartClassroom: () -> Unit,
    onStartPractice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Ink)
            }
            Text("课程详情", color = Muted)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            course.course.title,
            fontSize = 24.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "${course.course.level} · ${course.chapters.size} 个章节",
            color = Muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onStartClassroom,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    if (course.course.currentChapterIndex > 0) "继续上课" else "开始上课",
                )
            }
            OutlinedButton(
                onClick = onStartPractice,
                modifier = Modifier.weight(1f),
            ) {
                Text("做本章练习")
            }
        }
        if (course.course.topic.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            InfoCard("学习主题", course.course.topic)
        }
        if (course.course.goal.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            InfoCard("学习目标", course.course.goal)
        }
        Spacer(Modifier.height(18.dp))
        Text("课程大纲", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Ink)
        Spacer(Modifier.height(10.dp))
        course.chapters.sortedBy { it.orderIndex }.forEachIndexed { index, chapter ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "第 ${index + 1} 章",
                        color = Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        chapter.title,
                        color = Ink,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                    )
                    if (chapter.objectives.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        chapter.objectives.forEach { objective ->
                            Row {
                                Text("• ", color = Accent)
                                Text(objective, color = Muted, lineHeight = 21.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text("进入课堂后，AI 老师会按章节讲解、提问，并针对你的回答给出反馈。", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun InfoCard(label: String, value: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(label, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(value, color = Ink, lineHeight = 22.sp)
        }
    }
}
