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
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.provider.ConnectionTestResult
import com.openmaic.nativeapp.settings.ExternalTtsEndpoint
import com.openmaic.nativeapp.settings.ExternalTtsFormats
import com.openmaic.nativeapp.settings.FishAudioClient
import com.openmaic.nativeapp.settings.SettingsUiState
import com.openmaic.nativeapp.settings.TeacherAvatars
import com.openmaic.nativeapp.settings.TeacherStyles
import com.openmaic.nativeapp.settings.TeacherVoiceModes
import com.openmaic.nativeapp.settings.ThemeMode
import com.openmaic.nativeapp.settings.VoiceSampleStore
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
    onTeacherVoiceModeChange: (String) -> Unit,
    onFishKeyChange: (String) -> Unit,
    onExternalTtsBaseUrlChange: (String) -> Unit,
    onExternalTtsModelChange: (String) -> Unit,
    onExternalTtsVoiceChange: (String) -> Unit,
    onExternalTtsFormatChange: (String) -> Unit,
    onExternalKeyChange: (String) -> Unit,
    onClearExternalTtsKey: () -> Unit,
    onCustomVoiceTitleChange: (String) -> Unit,
    onCustomVoiceModelChange: (String) -> Unit,
    onExistingVoiceIdChange: (String) -> Unit,
    onLoadExistingVoices: () -> Unit,
    onUseExistingVoice: (String, String, String) -> Unit,
    onVoiceSamplePicked: (Uri) -> Unit,
    onVoiceSampleCleared: () -> Unit,
    onCloneVoice: () -> Unit,
    onClearFishKey: () -> Unit,
    onSaveTeacher: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val speaker = rememberTeacherSpeaker()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) onTeacherAvatarPicked(uri)
    }
    val voiceSamplePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) onVoiceSamplePicked(uri)
    }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var showExistingVoiceDialog by remember { mutableStateOf(false) }
    var voiceConsent by remember { mutableStateOf(false) }
    var lastVoiceNotice by remember { mutableStateOf(uiState.voiceNotice) }
    var lastTeacherNotice by remember { mutableStateOf(uiState.teacherNotice) }
    val teacher = uiState.teacher
    val voiceBusy = !uiState.teacherLoaded || uiState.teacherSaving || uiState.avatarImporting ||
        uiState.voiceCloning || uiState.voiceSampleImporting || uiState.voiceListing ||
        uiState.usingExistingVoice
    val hasFishKey = uiState.hasFishKey || uiState.fishKeyInput.isNotBlank()
    val externalEndpointReady = ExternalTtsEndpoint.resolve(teacher.externalTtsBaseUrl) != null
    val speechConfigReady = when {
        teacher.usesCustomVoice -> teacher.customVoiceId.isNotBlank()
        teacher.usesExternalVoice -> externalEndpointReady
        else -> true
    }
    LaunchedEffect(uiState.voiceSample?.path) {
        voiceConsent = false
    }
    LaunchedEffect(speaker.error) {
        speaker.error?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            speaker.clearError()
        }
    }
    LaunchedEffect(uiState.voiceNotice) {
        val notice = uiState.voiceNotice
        if (notice != null && notice != lastVoiceNotice) {
            Toast.makeText(context, notice.message, Toast.LENGTH_LONG).show()
        }
        if (notice != lastVoiceNotice) {
            lastVoiceNotice = notice
        }
    }
    LaunchedEffect(uiState.teacherNotice) {
        val notice = uiState.teacherNotice
        if (notice != null && notice != lastTeacherNotice) {
            val message = if (notice.detail.isNullOrBlank()) {
                notice.message
            } else {
                "${notice.message}：${notice.detail}"
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
        if (notice != lastTeacherNotice) {
            lastTeacherNotice = notice
        }
    }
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
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(18.dp),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("外观", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 18.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "夜间模式使用深色背景和更柔和的配色，适合晚上学习。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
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
        Text(
            "自定义老师的名字、头像、教学风格和声音；修改后会自动保存，未配置完整的远程音色不会覆盖当前语音。",
            color = Muted,
            fontSize = 13.sp,
            lineHeight = 20.sp,
        )
        if (!uiState.teacherLoaded) {
            Spacer(Modifier.height(8.dp))
            Text("正在读取老师设置…", color = Accent, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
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
                    enabled = !voiceBusy,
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
                                enabled = !voiceBusy,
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
                        enabled = !voiceBusy,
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
                            enabled = !voiceBusy,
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
                                enabled = !voiceBusy,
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
                    enabled = !voiceBusy,
                    minLines = 2,
                    maxLines = 4,
                    supportingText = { Text("最多 200 字") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = CardSurface),
            shape = RoundedCornerShape(18.dp),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("声音", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = teacher.voiceMode == TeacherVoiceModes.SYSTEM,
                        onClick = { onTeacherVoiceModeChange(TeacherVoiceModes.SYSTEM) },
                        enabled = !voiceBusy,
                        label = { Text("手机语音", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = teacher.usesCustomVoice,
                        onClick = { onTeacherVoiceModeChange(TeacherVoiceModes.CUSTOM) },
                        enabled = !voiceBusy,
                        label = { Text("自定义音色", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = teacher.usesExternalVoice,
                        onClick = { onTeacherVoiceModeChange(TeacherVoiceModes.EXTERNAL) },
                        enabled = !voiceBusy,
                        label = { Text("通用 TTS", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (teacher.voiceMode == TeacherVoiceModes.SYSTEM) {
                    Text(
                        "使用手机系统自带的文字转语音，不上传朗读文字。不同手机可用的中文语音不同。",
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
                            enabled = !voiceBusy,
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
                            color = WarnText,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    } else if (speaker.ready && speaker.voices.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "没有检测到中文语音。可以继续使用“跟随系统默认”，或在系统设置中安装中文 TTS。",
                            color = WarnText,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                } else if (teacher.usesCustomVoice) {
                    Text(
                        "可以使用你在 Fish Audio 账户里已有的音色，也可以用一段录音克隆新音色，再由 Fish Audio 在线朗读。朗读文字会发送给 Fish Audio；使用时需要联网。",
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("当前音色", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (teacher.customVoiceId.isNotBlank()) {
                            teacher.customVoiceTitle.ifBlank { "我的声音" }
                        } else {
                            "还没有可用音色"
                        },
                        color = if (teacher.customVoiceId.isNotBlank()) Ink else Muted,
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = uiState.fishKeyInput,
                        onValueChange = onFishKeyChange,
                        label = { Text("Fish Audio API Key") },
                        placeholder = {
                            Text(
                                if (uiState.hasFishKey) "已保存（不显示），输入新 Key 可替换"
                                else "填写 Fish Audio API Key",
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !voiceBusy,
                        supportingText = {
                            Text("使用 Android Keystore 加密保存；填写后点“保存老师设置”、选择已有音色或克隆成功时保存。Scoped Key 需包含语音合成和音色模型权限。")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(
                            onClick = { uriHandler.openUri(FISH_AUDIO_KEY_URL) },
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text("获取 API Key")
                        }
                        if (uiState.hasFishKey) {
                            TextButton(
                                onClick = onClearFishKey,
                                enabled = !voiceBusy,
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text("清除已保存的 Key", color = Muted)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "使用已有音色",
                        color = Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "已经用同一个 Fish Audio 账号或 API Key 创建过的音色，可以直接读取使用，不用重新准备录音。",
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            showExistingVoiceDialog = true
                            onLoadExistingVoices()
                        },
                        enabled = !voiceBusy && hasFishKey,
                    ) {
                        if (uiState.voiceListing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (uiState.voiceListing) "读取音色中…" else "读取我的音色")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = uiState.existingVoiceIdInput,
                        onValueChange = onExistingVoiceIdChange,
                        label = { Text("已有音色 ID") },
                        placeholder = { Text("粘贴音色 ID 或 Fish Audio 音色链接") },
                        singleLine = true,
                        enabled = !voiceBusy,
                        supportingText = {
                            Text("也可以从 fish.audio/m/... 音色链接中复制 ID；列表最多读取前 100 个。")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = {
                            onUseExistingVoice(uiState.existingVoiceIdInput.trim(), "", "")
                        },
                        enabled = !voiceBusy && uiState.existingVoiceIdInput.isNotBlank() && hasFishKey,
                    ) {
                        if (uiState.usingExistingVoice) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (uiState.usingExistingVoice) "正在启用…" else "使用这个音色")
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "选择后会立即保存并启用；需要有效的 Fish Audio API Key。",
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "或者克隆新音色",
                        color = Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = teacher.customVoiceTitle,
                        onValueChange = onCustomVoiceTitleChange,
                        label = { Text("新音色名称") },
                        placeholder = { Text("例如：我的声音") },
                        singleLine = true,
                        enabled = !voiceBusy,
                        supportingText = { Text("最多 40 字") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("参考录音", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    uiState.voiceSample?.let { sample ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = FieldSurface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(sample.displayName, color = Ink, fontSize = 13.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        buildString {
                                            append(formatSampleSize(sample.sizeBytes))
                                            sample.durationLabel?.let { append(" · 时长 $it") }
                                        },
                                        color = Muted,
                                        fontSize = 11.sp,
                                    )
                                    if (sample.durationMs != null &&
                                        sample.durationMs < VoiceSampleStore.RECOMMENDED_MIN_DURATION_MS
                                    ) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            "录音较短，建议至少 10 秒；太短可能影响克隆效果。",
                                            color = WarnText,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp,
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = onVoiceSampleCleared,
                                    enabled = !voiceBusy,
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text("移除", color = Muted)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedButton(
                        onClick = { voiceSamplePicker.launch("audio/*") },
                        enabled = !voiceBusy,
                    ) {
                        if (uiState.voiceSampleImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            when {
                                uiState.voiceSampleImporting -> "读取录音中…"
                                uiState.voiceSample == null -> "选择录音文件"
                                else -> "更换录音"
                            },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "建议 10–60 秒、清晰的单人声音，最多 20 MB；支持 WAV、MP3、M4A、OPUS 等格式。可以先用手机录音机录好再选择。",
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(
                            checked = voiceConsent,
                            onCheckedChange = { voiceConsent = it },
                            enabled = uiState.voiceSample != null && !voiceBusy,
                        )
                        Spacer(Modifier.width(4.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "我确认这是我自己或已获授权使用的声音",
                                color = Ink,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            Text(
                                "请勿克隆未经授权的声音，包括演员或游戏角色的配音。",
                                color = Muted,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onCloneVoice,
                        enabled = !voiceBusy &&
                            uiState.voiceSample != null &&
                            voiceConsent &&
                            hasFishKey,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (uiState.voiceCloning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = OnAccent,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            when {
                                uiState.voiceCloning -> "正在克隆…"
                                teacher.customVoiceId.isNotBlank() -> "重新克隆并保存"
                                else -> "克隆并保存音色"
                            },
                        )
                    }
                    Text(
                        "克隆成功会自动保存并启用该音色，参考录音会从本机缓存删除，音色模型保存在你的 Fish Audio 账户；重新克隆不会自动删除旧音色。克隆是否收费、额度如何计算，以 Fish Audio 官网为准。",
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("朗读模型", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = teacher.customVoiceModel != FishAudioClient.MODEL_STANDARD,
                            onClick = { onCustomVoiceModelChange(FishAudioClient.MODEL_FREE) },
                            enabled = !voiceBusy,
                            label = { Text("免费测试") },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = teacher.customVoiceModel == FishAudioClient.MODEL_STANDARD,
                            onClick = { onCustomVoiceModelChange(FishAudioClient.MODEL_STANDARD) },
                            enabled = !voiceBusy,
                            label = { Text("标准（计费）") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (teacher.customVoiceModel == FishAudioClient.MODEL_STANDARD) {
                            "s3-pro：按 Fish Audio 用量计费，约 $0.045 / 1000 个汉字（以官网为准）。"
                        } else {
                            "s3-pro-free：免费测试模型，有公平使用限制；如果受限可切换到标准模型。"
                        },
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                } else {
                    Text(
                        "通过任何兼容 OpenAI /audio/speech 的服务朗读，例如你自建的 TTS 或已获授权的音色服务。朗读文字会发送到该服务；是否收费取决于服务。",
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = teacher.externalTtsBaseUrl,
                        onValueChange = onExternalTtsBaseUrlChange,
                        label = { Text("服务 Base URL") },
                        placeholder = { Text("http://192.168.1.10:8880/v1") },
                        singleLine = true,
                        enabled = !voiceBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        supportingText = {
                            Text("会请求 地址/audio/speech；也可直接填写完整接口地址。")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (teacher.externalTtsBaseUrl.isNotBlank() && !externalEndpointReady) {
                        Text(
                            "地址无效：需以 http:// 或 https:// 开头，且不能带查询参数。",
                            color = WarnText,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = teacher.externalTtsModel,
                        onValueChange = onExternalTtsModelChange,
                        label = { Text("模型（可选）") },
                        placeholder = { Text("例如 tts-1；按服务文档填写") },
                        singleLine = true,
                        enabled = !voiceBusy,
                        supportingText = { Text("留空时不会发送 model 字段。") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = teacher.externalTtsVoice,
                        onValueChange = onExternalTtsVoiceChange,
                        label = { Text("音色（可选）") },
                        placeholder = { Text("例如 alloy；按服务文档填写") },
                        singleLine = true,
                        enabled = !voiceBusy,
                        supportingText = { Text("服务要求音色 ID 时填写；留空时不会发送 voice 字段。") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = uiState.externalKeyInput,
                        onValueChange = onExternalKeyChange,
                        label = { Text("API Key（可选）") },
                        placeholder = {
                            Text(
                                if (uiState.hasExternalKey) "已保存（不显示），输入新 Key 可替换"
                                else "本地服务可留空",
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !voiceBusy,
                        supportingText = {
                            Text("仅作为 Authorization: Bearer 发送，使用 Android Keystore 加密保存；本地服务可留空。HTTP 会明文传输，建议仅在可信网络使用。")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (uiState.hasExternalKey) {
                        TextButton(
                            onClick = onClearExternalTtsKey,
                            enabled = !voiceBusy,
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text("清除已保存的 Key", color = Muted)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("音频格式", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExternalTtsFormats.all.forEach { format ->
                            FilterChip(
                                selected = teacher.externalTtsFormat == format.id,
                                onClick = { onExternalTtsFormatChange(format.id) },
                                enabled = !voiceBusy,
                                label = { Text(format.label) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        ExternalTtsFormats.all
                            .firstOrNull { it.id == teacher.externalTtsFormat }
                            ?.description
                            .orEmpty(),
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                    if (!externalEndpointReady) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "填写有效地址后，通用 TTS 才会被自动启用并覆盖当前语音。",
                            color = Muted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                LabeledSlider(
                    label = "语速",
                    value = teacher.voiceRate,
                    range = 0.5f..2.0f,
                    enabled = !voiceBusy,
                    onChange = onTeacherRateChange,
                )
                LabeledSlider(
                    label = "音调",
                    value = teacher.voicePitch,
                    range = 0.5f..2.0f,
                    enabled = !voiceBusy,
                    onChange = onTeacherPitchChange,
                )
                if (teacher.usesCustomVoice) {
                    Text(
                        "音色由参考录音决定；语速和音调在本机调整。",
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                } else if (teacher.usesExternalVoice) {
                    Text(
                        "音色和参数由服务决定；语速和音调在手机播放时调整。",
                        color = Muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动朗读老师回复", color = Ink, fontSize = 14.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            when {
                                teacher.usesCustomVoice ->
                                    "开启后，每条新回复会自动发给 Fish Audio 合成并朗读，可能产生费用或受免费额度限制；也可以点回复上的喇叭手动朗读。"
                                teacher.usesExternalVoice ->
                                    "开启后，每条新回复会自动发给你配置的通用 TTS 服务合成并朗读，可能受服务限制；也可以点回复上的喇叭手动朗读。"
                                else ->
                                    "开启后，课堂里每次回复完成会自动朗读；也可以点回复上的喇叭手动朗读。"
                            },
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    Switch(
                        checked = teacher.autoSpeak,
                        onCheckedChange = onTeacherAutoSpeakChange,
                        enabled = !voiceBusy,
                    )
                }
                if (speaker.busy) {
                    Spacer(Modifier.height(6.dp))
                    Text("正在合成或播放语音…", color = Accent, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val sample = "你好，我是${teacher.displayName}。${teacher.style.instruction}现在开始学习吧。"
                            speaker.speak(
                                sample,
                                teacher,
                                fishKeyOverride = uiState.fishKeyInput,
                                externalKeyOverride = uiState.externalKeyInput,
                            )
                        },
                        enabled = !voiceBusy && speechConfigReady,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("试听")
                    }
                    Button(
                        onClick = onSaveTeacher,
                        enabled = !voiceBusy,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (uiState.teacherSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = OnAccent,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (uiState.teacherSaving) "保存中…" else "保存老师设置")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "修改会自动保存；“保存老师设置”还会保存新填写的 Fish Audio 或通用 TTS API Key 并校验设置。",
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        uiState.voiceNotice?.let { result ->
            Spacer(Modifier.height(14.dp))
            ResultSurface(result)
        }
        uiState.teacherNotice?.let { result ->
            Spacer(Modifier.height(14.dp))
            ResultSurface(result)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "模型供应商由你决定：任何兼容 OpenAI Chat Completions 与 /models 接口的服务都可以使用；通用 TTS 兼容 /audio/speech 接口。",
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
                            color = ErrorText,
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
    if (showExistingVoiceDialog) {
        val listNotice = uiState.voiceNotice?.takeIf { !it.ok }
        AlertDialog(
            onDismissRequest = {
                if (!uiState.usingExistingVoice) showExistingVoiceDialog = false
            },
            title = { Text("选择已有音色") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    when {
                        uiState.voiceListing -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("正在读取 Fish Audio 音色…", color = Muted, fontSize = 13.sp)
                            }
                        }
                        uiState.existingVoices.isEmpty() -> {
                            Text(
                                listNotice?.let { notice ->
                                    notice.message +
                                        notice.detail
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { "：$it" }
                                            .orEmpty()
                                } ?: "没有读取到已有音色。",
                                color = if (listNotice != null) ErrorText else Muted,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "可以确认 API Key 有音色模型读取权限，或关闭后在“已有音色 ID”里手动填写。",
                                color = Muted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        else -> {
                            listNotice?.let { notice ->
                                Text(
                                    notice.message +
                                        notice.detail
                                            ?.takeIf { it.isNotBlank() }
                                            ?.let { "：$it" }
                                            .orEmpty(),
                                    color = ErrorText,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            uiState.existingVoices.forEachIndexed { index, voice ->
                                if (index > 0) Spacer(Modifier.height(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = FieldSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !uiState.usingExistingVoice) {
                                            onUseExistingVoice(voice.id, voice.title, voice.state)
                                            showExistingVoiceDialog = false
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                voice.title.ifBlank { "未命名音色" },
                                                color = Ink,
                                                fontSize = 14.sp,
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                buildString {
                                                    append("ID：")
                                                    append(voice.id)
                                                    val stateLabel = existingVoiceStateLabel(voice.state)
                                                    if (stateLabel.isNotBlank()) append(" · $stateLabel")
                                                },
                                                color = Muted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text("使用", color = Accent, fontSize = 13.sp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "最多显示前 100 个音色；找不到时可在“已有音色 ID”里手动填写。",
                                color = Muted,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onLoadExistingVoices,
                    enabled = !uiState.voiceListing && !uiState.usingExistingVoice,
                ) {
                    Text("刷新")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExistingVoiceDialog = false },
                    enabled = !uiState.usingExistingVoice,
                ) {
                    Text("关闭")
                }
            },
        )
    }
}

private fun existingVoiceStateLabel(state: String): String {
    val value = state.trim().lowercase()
    return when {
        value.isBlank() -> ""
        value == "trained" || value == "ready" || value == "completed" -> "可用"
        value.contains("fail") || value.contains("error") -> "不可用"
        else -> "处理中"
    }
}

@Composable
private fun ResultSurface(result: ConnectionTestResult) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (result.ok) AccentSoft else ErrorSurface,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                result.message,
                color = if (result.ok) Accent else ErrorText,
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

private const val FISH_AUDIO_KEY_URL = "https://fish.audio/app/developers/get-started/"

private fun formatSampleSize(bytes: Long): String =
    if (bytes >= 1024L * 1024L) {
        String.format(Locale.getDefault(), "%.2f MB", bytes / (1024.0 * 1024.0))
    } else {
        String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0)
    }
