package com.openmaic.nativeapp.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.data.CourseSummary
import com.openmaic.nativeapp.data.FavoriteMessageRow

@Composable
fun FavoritesScreen(
    courses: List<CourseSummary>,
    messages: List<FavoriteMessageRow>,
    error: String?,
    onCourseClick: (String) -> Unit,
    onOpenMessage: (String, Int) -> Unit,
    onToggleCourseFavorite: (String, Boolean) -> Unit,
    onToggleMessageFavorite: (String, Boolean) -> Unit,
    deletingCourseId: String? = null,
    deleteError: String? = null,
    onDeleteCourse: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var pendingDelete by remember { mutableStateOf<CourseSummary?>(null) }
    val favoriteCourses = courses.filter { it.course.favorite }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text("收藏", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text("收藏的课程与课堂片段，方便随时回来接着学。", color = Muted)
        Spacer(Modifier.height(16.dp))
        error?.let {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFFBEAEA),
            ) {
                Text(
                    it,
                    modifier = Modifier.padding(14.dp),
                    color = Color(0xFFB3261E),
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        deleteError?.let { message ->
            if (message.isNotBlank()) {
                ErrorNotice(message)
                Spacer(Modifier.height(12.dp))
            }
        }
        if (favoriteCourses.isEmpty() && messages.isEmpty()) {
            EmptyState("还没有收藏。在课程详情、课程卡片或老师的课堂回复上点星标，就会出现在这里。")
            Spacer(Modifier.height(18.dp))
            return@Column
        }
        if (favoriteCourses.isNotEmpty()) {
            SectionTitle("收藏的课程", favoriteCourses.size)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                favoriteCourses.forEach { summary ->
                    CourseCard(
                        summary = summary,
                        onClick = { onCourseClick(summary.course.id) },
                        onToggleFavorite = {
                            onToggleCourseFavorite(summary.course.id, !summary.course.favorite)
                        },
                        onDelete = { pendingDelete = summary },
                        deleting = deletingCourseId == summary.course.id,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        if (messages.isNotEmpty()) {
            SectionTitle("课堂片段", messages.size)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                messages.forEach { row ->
                    FavoriteMessageCard(
                        row = row,
                        onOpen = {
                            onOpenMessage(row.message.courseId, row.message.chapterIndex)
                        },
                        onRemove = {
                            onToggleMessageFavorite(row.message.id, false)
                        },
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
private fun SectionTitle(title: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Ink)
        Spacer(Modifier.width(8.dp))
        Text("$count", color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun FavoriteMessageCard(
    row: FavoriteMessageRow,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 14.dp, end = 8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        row.courseTitle,
                        color = Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        chapterLabel(row),
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Default.Star,
                        contentDescription = "取消收藏",
                        tint = Accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                row.message.content,
                color = Ink,
                lineHeight = 22.sp,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text("点开继续这段对话", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun chapterLabel(row: FavoriteMessageRow): String = buildString {
    append("第 ")
    append(row.message.chapterIndex + 1)
    append(" 章")
    val title = row.chapterTitle
    if (!title.isNullOrBlank()) {
        append(" · ")
        append(title)
    }
}
