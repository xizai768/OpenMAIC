package com.openmaic.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.openmaic.nativeapp.course.ClassroomState
import com.openmaic.nativeapp.data.CourseWithChapters

@Composable
fun ClassroomScreen(
    course: CourseWithChapters,
    classroom: ClassroomState,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onRetry: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chapters = remember(course) { course.chapters.sortedBy { it.orderIndex } }
    val chapter = chapters.getOrNull(classroom.chapterIndex)
    var input by remember(classroom.chapterIndex) { mutableStateOf("") }
    val listState = rememberLazyListState()

    val streamingVisible = classroom.streaming.isNotEmpty()
    val itemCount = classroom.messages.size +
        (if (streamingVisible) 1 else 0) +
        (if (classroom.busy && !streamingVisible) 1 else 0) +
        (if (classroom.error != null) 1 else 0)
    LaunchedEffect(itemCount, classroom.streaming.length) {
        if (itemCount > 0) listState.scrollToItem(itemCount - 1)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Ink)
            }
            Column(Modifier.weight(1f)) {
                Text("课堂", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 18.sp)
                Text(
                    course.course.title,
                    color = Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "第 ${classroom.chapterIndex + 1} / ${chapters.size} 章",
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
            }
            TextButton(
                onClick = onPreviousChapter,
                enabled = !classroom.busy && classroom.chapterIndex > 0,
            ) {
                Text("上一章")
            }
            TextButton(
                onClick = onNextChapter,
                enabled = !classroom.busy && classroom.chapterIndex < chapters.size - 1,
            ) {
                Text("下一章")
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(classroom.messages, key = { it.id }) { message ->
                MessageBubble(role = message.role, content = message.content)
            }
            if (streamingVisible) {
                item(key = "streaming") {
                    MessageBubble(role = "assistant", content = classroom.streaming)
                }
            }
            if (classroom.busy && !streamingVisible) {
                item(key = "thinking") {
                    Text("老师正在思考…", color = Muted, fontSize = 13.sp)
                }
            }
            classroom.error?.let { error ->
                item(key = "error") {
                    ClassroomError(error, onRetry)
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("写下你的回答…") },
                enabled = !classroom.busy,
                maxLines = 4,
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        input = ""
                        onSend(text)
                    }
                },
                enabled = !classroom.busy && input.isNotBlank(),
            ) {
                Text("发送")
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MessageBubble(role: String, content: String) {
    val isUser = role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.86f),
            shape = RoundedCornerShape(16.dp),
            color = if (isUser) Accent else Color.White,
        ) {
            Text(
                content,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                color = if (isUser) Color.White else Ink,
                lineHeight = 22.sp,
            )
        }
    }
}

@Composable
private fun ClassroomError(message: String, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFFBEAEA),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(message, color = Color(0xFFB3261E), lineHeight = 21.sp)
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = onRetry,
                contentPadding = PaddingValues(0.dp),
            ) {
                Text("重试", color = Accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
