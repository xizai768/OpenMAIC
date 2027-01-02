package com.openmaic.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.data.CourseSummary

@Composable
fun HomeScreen(
    courses: List<CourseSummary>,
    providerReady: Boolean,
    teacherName: String,
    teacherAvatarPreset: String,
    teacherAvatarImage: String,
    onCreateClick: () -> Unit,
    onCourseClick: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    onGoSettings: () -> Unit,
    deletingCourseId: String? = null,
    deleteError: String? = null,
    onDeleteCourse: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var pendingDelete by remember { mutableStateOf<CourseSummary?>(null) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TeacherAvatar(
                presetId = teacherAvatarPreset,
                imageName = teacherAvatarImage,
                size = 44.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(teacherName, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("你的 AI 学习伙伴", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "把一个问题，变成一堂课。",
            fontSize = 27.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
        )
        Spacer(Modifier.height(10.dp))
        Text("你的 AI 多智能体互动课堂", color = Muted, fontSize = 15.sp)
        Spacer(Modifier.height(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(HeroStart, HeroEnd)))
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(AccentSoft, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Accent,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("新建学习主题", color = Accent, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
                Text("从一个你想弄懂的问题开始，让 AI 老师和同学陪你探索。", color = Ink, lineHeight = 23.sp)
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onCreateClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("开始创建")
                }
            }
        }
        if (!providerReady) {
            Spacer(Modifier.height(14.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = WarnSurface),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("还没有配置模型服务", fontWeight = FontWeight.SemiBold, color = Ink)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "生成课程需要先在设置里填写 Base URL、模型名称和 API Key。",
                        color = Muted,
                        lineHeight = 21.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = onGoSettings,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text("去设置", color = Accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        deleteError?.let { message ->
            if (message.isNotBlank()) {
                ErrorNotice(message)
                Spacer(Modifier.height(12.dp))
            }
        }
        Text("最近学习", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Ink)
        Spacer(Modifier.height(10.dp))
        if (courses.isEmpty()) {
            EmptyState("这里会显示你最近创建或继续学习的课程。")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                courses.forEach { summary ->
                    CourseCard(
                        summary = summary,
                        onClick = { onCourseClick(summary.course.id) },
                        onToggleFavorite = {
                            onToggleFavorite(summary.course.id, !summary.course.favorite)
                        },
                        onDelete = { pendingDelete = summary },
                        deleting = deletingCourseId != null,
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

@Composable
internal fun CourseCard(
    summary: CourseSummary,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    deleting: Boolean = false,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    summary.course.title,
                    modifier = Modifier.weight(1f),
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                )
                if (onToggleFavorite != null) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            if (summary.course.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = if (summary.course.favorite) "取消收藏" else "收藏课程",
                            tint = if (summary.course.favorite) Accent else Muted,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                if (onDelete != null) {
                    Box {
                        IconButton(
                            onClick = { if (!deleting) menuExpanded = true },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = "课程操作",
                                tint = if (deleting) Muted.copy(alpha = 0.38f) else Muted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("删除课程", color = ErrorText) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = ErrorText,
                                    )
                                },
                                enabled = !deleting,
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${summary.course.level} · ${summary.chapterCount} 个章节",
                color = Muted,
                fontSize = 13.sp,
            )
        }
    }
}
