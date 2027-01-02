package com.openmaic.nativeapp.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun EmptyState(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
    ) {
        Text(message, modifier = Modifier.padding(18.dp), color = Muted, lineHeight = 22.sp)
    }
}

@Composable
fun ErrorNotice(message: String) {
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

@Composable
fun DeleteCourseDialog(
    courseTitle: String,
    deleting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = { Text("删除课程？") },
        text = {
            Text(
                "将永久删除「${courseTitle.ifBlank { "未命名课程" }}」及其章节、课堂对话、练习和材料，收藏的课程片段也会移除。此操作不可恢复。",
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !deleting,
            ) {
                Text(if (deleting) "删除中…" else "删除", color = Color(0xFFB3261E))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !deleting,
            ) {
                Text("取消")
            }
        },
    )
}
