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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmaic.nativeapp.settings.SettingsUiState

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    onClearApiKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text("设置", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text("配置你自己的模型服务（OpenAI-compatible）。API Key 只保存在本机。", color = Muted)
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
        Spacer(Modifier.height(24.dp))
        Text(
            "模型供应商由你决定：任何兼容 OpenAI Chat Completions 与 /models 接口的服务都可以使用。",
            color = Muted,
            fontSize = 13.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(16.dp))
    }
}
