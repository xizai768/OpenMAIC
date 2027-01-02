package com.openmaic.nativeapp.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.provider.ConnectionTestResult
import com.openmaic.nativeapp.settings.SettingsUiState
import com.openmaic.nativeapp.settings.TeacherAvatars
import com.openmaic.nativeapp.settings.TeacherStyles
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    onClearApiKey: () -> Unit,
    onTeacherNameChange: (String) -> Unit,
    onTeacherStyleChange: (String) -> Unit,
    onTeacherCustomPromptChange: (String) -> Unit,
    onTeacherPresetChange: (String) -> Unit,
    onTeacherAvatarPicked: (Uri) -> Unit,
    onTeacherCustomAvatarRemoved: () -> Unit,
    onTeacherVoiceChange: (String) -> Unit,
    onTeacherRateChange: (Float) -> Unit,
    onTeacherPitchChange: (Float) -> Unit,
    onTeacherAutoSpeakChange: (Boolean) -> Unit,
    onSaveTeacher: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val speaker = rememberTeacherSpeaker()
    val context = LocalContext.current
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) onTeacherAvatarPicked(uri)
    }
    var showVoiceDialog by remember { mutableStateOf(false) }
    val teacher = uiState.teacher
    val currentVoiceLabel = when {
        teacher.voiceName.isBlank() -> "跟随系统默认"
        !speaker.ready -> "正在加载系统语音…"
        else -> speaker.voices.firstOrNull { it.name == teacher.voiceName }?.let { voice ->
            voice.label + if (voice.networkRequired) "（需联网）" else ""
        } ?: "当前语音不可用，将使用系统默认"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text("设置", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text("配置你自己的模型服务、老师形象与声音。API Key 只保存在本机。", color = Muted)
        Spacer(Modifier.height(20.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("模型服务", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 18.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = uiState.baseUrl,
                    onValueChange = onBaseUrlChange,
                    label = { Text("Base URL") },
                    placeholder = { Text("https://api.example.com/v1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = uiState.model,
                    onValueChange = onModelChange,
                    label = { Text("模型名称") },
                    placeholder = { Text("填写服务商文档里的模型 ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = uiState.apiKeyInput,
                    onValueChange = onApiKeyChange,
                    label = { Text("API Key") },
                    placeholder = {
                        Text(
                            if (uiState.hasApiKey) "已保存（不显示），输入新 Key 可替换"
                            else "填写你自己的 API Key",
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    supportingText = {
                        Text("使用 Android Keystore 加密保存在本机，不会写入日志。")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onSave,
                        enabled = !uiState.saving,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (uiState.saving) "保存中…" else "保存")
                    }
                    OutlinedButton(
                        onClick = onTest,
                        enabled = !uiState.testing,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (uiState.testing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (uiState.testing) "测试中…" else "测试连接")
                    }
                }
                if (uiState.hasApiKey) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = onClearApiKey,
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text("清除已保存的 API Key", color = Muted)
                    }
                }
            }
        }
        uiState.result?.let { result ->
            Spacer(Modifier.height(14.dp))
            ResultSurface(result)
        }
        Spacer(Modifier.height(26.dp))
        Text("老师形象与声音", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text("自定义老师的名字、头像、教学风格和声音。", color = Muted, fontSize = 13.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(12.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp),
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeacherAvatar(
                        presetId = teacher.avatarPreset,
                        imageName = teacher.avatarImage,
                        size = 64.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("我的老师", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            teacher.displayName,
                            color = Ink,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(teacher.style.label, color = Muted, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("名字", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = teacher.name,
                    onValueChange = onTeacherNameChange,
                    singleLine = true,
                    enabled = !uiState.teacherSaving,
                    placeholder = { Text("给老师起个名字") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text("头像", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TeacherAvatars.all.forEach { preset ->
                        val selected = teacher.avatarImage.isBlank() && teacher.avatarPreset == preset.id
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable(
                                enabled = !uiState.teacherSaving && !uiState.avatarImporting,
                            ) { onTeacherPresetChange(preset.id) },
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.color))
                                    .then(
                                        if (selected) {
                                            Modifier.border(2.dp, Accent, CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(preset.emoji, fontSize = 22.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                preset.label,
                                color = if (selected) Accent else Muted,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { avatarPicker.launch("image/*") },
                        enabled = !uiState.teacherSaving && !uiState.avatarImporting,
                    ) {
                        if (uiState.avatarImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (uiState.avatarImporting) "读取图片中…" else "从相册选择")
                    }
                    if (teacher.avatarImage.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = onTeacherCustomAvatarRemoved,
                            enabled = !uiState.teacherSaving && !uiState.avatarImporting,
                        ) {
                            Text("移除自定义头像", color = Muted)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("头像只保存在本机。", color = Muted, fontSize = 11.sp)
                Spacer(Modifier.height(16.dp))
                Text("教学风格", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                TeacherStyles.all.chunked(2).forEach { rowStyles ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowStyles.forEach { style ->
                            FilterChip(
                                selected = teacher.styleKey == style.key,
                                onClick = { onTeacherStyleChange(style.key) },
                                enabled = !uiState.teacherSaving,
                                label = { Text(style.label) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text(teacher.style.instruction, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = teacher.customPrompt,
                    onValueChange = onTeacherCustomPromptChange,
                    label = { Text("教学风格补充（可选）") },
                    placeholder = { Text("例如：多举生活中的例子，语气活泼一点") },
                    enabled = !uiState.teacherSaving,
                    minLines = 2,
                    maxLines = 4,
                    supportingText = { Text("最多 200 字") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(18.dp),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("声音", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 18.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "使用手机系统自带的文字转语音，不会上传录音。不同手机可用的中文语音不同。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("语音", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(currentVoiceLabel, color = Ink, fontSize = 14.sp)
                    }
                    OutlinedButton(
                        onClick = { showVoiceDialog = true },
                        enabled = !uiState.teacherSaving,
                    ) {
                        Text("选择语音")
                    }
                }
                if (!speaker.ready && !speaker.failed) {
                    Spacer(Modifier.height(6.dp))
                    Text("正在加载系统语音…", color = Muted, fontSize = 12.sp)
                }
                if (speaker.failed) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "当前设备没有可用的文字转语音引擎，请在系统设置中检查或安装中文语音。",
                        color = Color(0xFF9B4A00),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                } else if (speaker.ready && speaker.voices.isEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "没有检测到中文语音。可以继续使用“跟随系统默认”，或在系统设置中安装中文 TTS。",
                        color = Color(0xFF9B4A00),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
                Spacer(Modifier.height(14.dp))
                LabeledSlider(
                    label = "语速",
                    value = teacher.voiceRate,
                    range = 0.5f..2.0f,
                    enabled = !uiState.teacherSaving,
                    onChange = onTeacherRateChange,
                )
                LabeledSlider(
                    label = "音调",
                    value = teacher.voicePitch,
                    range = 0.5f..2.0f,
                    enabled = !uiState.teacherSaving,
                    onChange = onTeacherPitchChange,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动朗读老师回复", color = Ink, fontSize = 14.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "开启后，课堂里每次回复完成会自动朗读；也可以点回复上的喇叭手动朗读。",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    Switch(
                        checked = teacher.autoSpeak,
                        onCheckedChange = onTeacherAutoSpeakChange,
                        enabled = !uiState.teacherSaving,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val sample = "你好，我是${teacher.displayName}。${teacher.style.instruction}现在开始学习吧。"
                            val ok = speaker.speak(
                                sample,
                                teacher.voiceName,
                                teacher.voiceRate,
                                teacher.voicePitch,
                            )
                            if (!ok) {
                                Toast.makeText(
                                    context,
                                    "系统语音不可用，请检查文字转语音设置",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        enabled = !uiState.teacherSaving,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("试听")
                    }
                    Button(
                        onClick = onSaveTeacher,
                        enabled = !uiState.teacherSaving && !uiState.avatarImporting,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (uiState.teacherSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (uiState.teacherSaving) "保存中…" else "保存老师设置")
                    }
                }
            }
        }
        uiState.teacherNotice?.let { result ->
            Spacer(Modifier.height(14.dp))
            ResultSurface(result)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "模型供应商由你决定：任何兼容 OpenAI Chat Completions 与 /models 接口的服务都可以使用。",
            color = Muted,
            fontSize = 13.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(16.dp))
    }

    if (showVoiceDialog) {
        AlertDialog(
            onDismissRequest = { showVoiceDialog = false },
            title = { Text("选择老师语音") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    VoiceOptionRow(
                        label = "跟随系统默认",
                        sublabel = "使用系统的中文语音设置",
                        selected = teacher.voiceName.isBlank(),
                    ) {
                        onTeacherVoiceChange("")
                        showVoiceDialog = false
                    }
                    speaker.voices.forEach { option ->
                        VoiceOptionRow(
                            label = option.label + if (option.networkRequired) "（需联网）" else "",
                            sublabel = "${option.localeLabel} · ${option.name}",
                            selected = teacher.voiceName == option.name,
                        ) {
                            onTeacherVoiceChange(option.name)
                            showVoiceDialog = false
                        }
                    }
                    if (!speaker.ready && !speaker.failed) {
                        Spacer(Modifier.height(6.dp))
                        Text("正在加载系统语音…", color = Muted, fontSize = 13.sp)
                    }
                    if (speaker.failed) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "系统文字转语音不可用，请检查系统设置。",
                            color = Color(0xFFB3261E),
                            fontSize = 13.sp,
                        )
                    }
                    if (speaker.ready && speaker.voices.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "系统没有提供中文语音。",
                            color = Muted,
                            fontSize = 13.sp,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVoiceDialog = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun ResultSurface(result: ConnectionTestResult) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (result.ok) Color(0xFFE7F1EF) else Color(0xFFFBEAEA),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                result.message,
                color = if (result.ok) Accent else Color(0xFFB3261E),
                fontWeight = FontWeight.SemiBold,
            )
            if (!result.detail.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(result.detail, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.width(44.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        )
        Text(
            String.format(Locale.getDefault(), "%.1f×", value),
            color = Ink,
            fontSize = 12.sp,
            modifier = Modifier.width(42.dp),
        )
    }
}

@Composable
private fun VoiceOptionRow(
    label: String,
    sublabel: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = Ink, fontSize = 14.sp)
            if (!sublabel.isNullOrBlank()) {
                Text(sublabel, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
    }
}
