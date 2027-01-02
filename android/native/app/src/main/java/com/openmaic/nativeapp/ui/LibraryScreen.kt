package com.openmaic.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.data.CourseSummary

@Composable
fun LibraryScreen(
    courses: List<CourseSummary>,
    onCourseClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text("课程库", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text("保存、整理并继续你的互动课程。", color = Muted)
        Spacer(Modifier.height(20.dp))
        if (courses.isEmpty()) {
            EmptyState("课程生成后会保存在本机，并出现在这里。")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                courses.forEach { summary ->
                    CourseCard(
                        summary = summary,
                        onClick = { onCourseClick(summary.course.id) },
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}
