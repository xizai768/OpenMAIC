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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.course.CourseUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateCourseScreen(
    topic: String,
    goal: String,
    level: String,
    generating: Boolean,
    providerReady: Boolean,
    error: String?,
    onTopicChange: (String) -> Unit,
    onGoalChange: (String) -> Unit,
    onLevelChange: (String) -> Unit,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onGoSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel, enabled = !generating) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Ink)
            }
            Text("新建学习主题", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 18.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text("你想弄懂什么？", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text("AI 会据此生成一份可继续学习的课程大纲。", color = Muted, lineHeight = 21.sp)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = topic,
            onValueChange = onTopicChange,
            label = { Text("学习主题或问题") },
            placeholder = { Text("例如：牛顿第二定律为什么成立？") },
            minLines = 2,
            enabled = !generating,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = goal,
            onValueChange = onGoalChange,
            label = { Text("学习目标（可选）") },
            placeholder = { Text("例如：能独立解决基础习题") },
            enabled = !generating,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text("难度", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CourseUiState.LEVELS.forEach { item ->
                FilterChip(
                    selected = level == item,
                    onClick = { onLevelChange(item) },
                    enabled = !generating,
                    label = { Text(item) },
                )
            }
        }
        if (!providerReady) {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4E5)),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("还没有配置模型服务", fontWeight = FontWeight.SemiBold, color = Ink)
                    Spacer(Modifier.height(4.dp))
                    Text("生成课程需要模型服务，请先去设置里填写。", color = Muted, lineHeight = 21.sp)
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = onGoSettings,
                        enabled = !generating,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text("去设置", color = Accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        error?.let {
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFFBEAEA),
            ) {
                Text(
                    it,
                    modifier = Modifier.padding(14.dp),
                    color = Color(0xFFB3261E),
                    lineHeight = 21.sp,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onGenerate,
            enabled = !generating && topic.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (generating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(if (generating) "正在生成课程…" else "生成课程")
        }
        if (generating) {
            Spacer(Modifier.height(8.dp))
            Text("正在请求模型设计课程大纲，请稍候…", color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(18.dp))
    }
}
