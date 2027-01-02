package com.openmaic.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.data.CourseSummary

@Composable
fun LibraryScreen(
    courses: List<CourseSummary>,
    onCourseClick: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    deletingCourseId: String? = null,
    deleteError: String? = null,
    onDeleteCourse: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showFavoritesOnly by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CourseSummary?>(null) }
    val visible = if (showFavoritesOnly) courses.filter { it.course.favorite } else courses
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text("课程库", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text("保存、整理并继续你的互动课程。", color = Muted)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showFavoritesOnly,
                onClick = { showFavoritesOnly = false },
                label = { Text("全部") },
            )
            FilterChip(
                selected = showFavoritesOnly,
                onClick = { showFavoritesOnly = true },
                label = { Text("收藏") },
            )
        }
        Spacer(Modifier.height(12.dp))
        deleteError?.let { message ->
            if (message.isNotBlank()) {
                ErrorNotice(message)
                Spacer(Modifier.height(12.dp))
            }
        }
        if (courses.isEmpty()) {
            EmptyState("课程生成后会保存在本机，并出现在这里。")
        } else if (visible.isEmpty()) {
            EmptyState("还没有收藏的课程。在课程详情或课程卡片上点星标即可收藏。")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visible.forEach { summary ->
                    CourseCard(
                        summary = summary,
                        onClick = { onCourseClick(summary.course.id) },
                        onToggleFavorite = {
                            onToggleFavorite(summary.course.id, !summary.course.favorite)
                        },
                        onDelete = { pendingDelete = summary },
                        deleting = deletingCourseId == summary.course.id,
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
    pendingDelete?.let { summary ->
        DeleteCourseDialog(
            courseTitle = summary.course.title,
            deleting = deletingCourseId == summary.course.id,
            onConfirm = {
                pendingDelete = null
                onDeleteCourse(summary.course.id)
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
