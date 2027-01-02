package com.openmaic.nativeapp.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.openmaic.nativeapp.data.CourseWithChapters
import com.openmaic.nativeapp.materials.MaterialKind

@Composable
fun CourseDetailScreen(
    course: CourseWithChapters,
    importingMaterials: Boolean,
    materialError: String?,
    onBack: () -> Unit,
    onStartClassroom: () -> Unit,
    onStartPractice: () -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onImportMaterials: (List<Uri>) -> Unit,
    onDeleteMaterial: (String) -> Unit,
    deletingCourse: Boolean = false,
    deleteError: String? = null,
    onDeleteCourse: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onImportMaterials(uris)
    }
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
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { onToggleFavorite(!course.course.favorite) }) {
                Icon(
                    if (course.course.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = if (course.course.favorite) "取消收藏" else "收藏课程",
                    tint = if (course.course.favorite) Accent else Muted,
                )
            }
            IconButton(
                onClick = { showDeleteDialog = true },
                enabled = !deletingCourse,
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "删除课程",
                    tint = Color(0xFFB3261E),
                )
            }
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
            buildString {
                append(course.course.level)
                append(" · ")
                append(course.chapters.size)
                append(" 个章节")
                if (course.materials.isNotEmpty()) {
                    append(" · ")
                    append(course.materials.size)
                    append(" 份材料")
                }
            },
            color = Muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(14.dp))
        deleteError?.let { message ->
            if (message.isNotBlank()) {
                ErrorNotice(message)
                Spacer(Modifier.height(12.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("学习材料", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Ink)
                Text(
                    "材料会用于备课、课堂讲解和练习出题。",
                    color = Muted,
                    fontSize = 12.sp,
                )
            }
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !importingMaterials,
            ) {
                if (importingMaterials) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (importingMaterials) "导入中…" else "导入材料")
            }
        }
        if (importingMaterials) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text("正在提取材料文字…", color = Muted, fontSize = 13.sp)
            }
        }
        materialError?.let { message ->
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFFBEAEA),
            ) {
                Text(
                    message,
                    modifier = Modifier.padding(14.dp),
                    color = Color(0xFFB3261E),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }
        if (course.materials.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            course.materials.sortedBy { it.createdAt }.forEach { material ->
                MaterialRow(
                    name = material.name,
                    kindLabel = MaterialKind.entries.firstOrNull { it.name == material.kind }?.label
                        ?: "文件",
                    sizeBytes = material.sizeBytes,
                    charCount = material.charCount,
                    preview = material.text.take(140),
                    note = material.note,
                    error = null,
                    extracting = false,
                    onRemove = { onDeleteMaterial(material.id) },
                )
                Spacer(Modifier.height(8.dp))
            }
        } else if (!importingMaterials) {
            Spacer(Modifier.height(10.dp))
            EmptyState("还没有材料。可以添加 PDF、照片、Word、PPT、Excel 或文本作为课程参考。")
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
    if (showDeleteDialog) {
        DeleteCourseDialog(
            courseTitle = course.course.title,
            deleting = deletingCourse,
            onConfirm = {
                showDeleteDialog = false
                onDeleteCourse()
            },
            onDismiss = { showDeleteDialog = false },
        )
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
