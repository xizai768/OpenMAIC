package com.openmaic.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openmaic.nativeapp.settings.SettingsViewModel
import com.openmaic.nativeapp.ui.Accent
import com.openmaic.nativeapp.ui.Canvas
import com.openmaic.nativeapp.ui.Ink
import com.openmaic.nativeapp.ui.Muted
import com.openmaic.nativeapp.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Accent,
                onPrimary = Color.White,
                background = Canvas,
                surface = Color.White,
                onSurface = Ink
            )) {
                OpenMaicApp()
            }
        }
    }
}

@Composable
private fun OpenMaicApp() {
    var selected by remember { mutableIntStateOf(0) }
    val settingsViewModel: SettingsViewModel = viewModel()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val tabs = listOf("学习空间", "课程库", "设置")
    Scaffold(
        containerColor = Canvas,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = {
                            Icon(
                                imageVector = when (index) {
                                    0 -> Icons.Default.AutoAwesome
                                    1 -> Icons.Default.Book
                                    else -> Icons.Default.Settings
                                },
                                contentDescription = label
                            )
                        },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 22.dp),
        ) {
            Spacer(Modifier.height(26.dp))
            Text("OPENMAIC", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            when (selected) {
                0 -> HomeScreen()
                1 -> LibraryScreen()
                else -> SettingsScreen(
                    uiState = settingsState,
                    onBaseUrlChange = settingsViewModel::onBaseUrlChange,
                    onModelChange = settingsViewModel::onModelChange,
                    onApiKeyChange = settingsViewModel::onApiKeyChange,
                    onSave = settingsViewModel::save,
                    onTest = settingsViewModel::testConnection,
                    onClearApiKey = settingsViewModel::clearApiKey,
                )
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    Text("把一个问题，变成一堂课。", fontSize = 27.sp, lineHeight = 35.sp, fontWeight = FontWeight.SemiBold, color = Ink)
    Spacer(Modifier.height(10.dp))
    Text("你的 AI 多智能体互动课堂", color = Muted, fontSize = 15.sp)
    Spacer(Modifier.height(24.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE7F1EF))
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Accent)
                Text("  新建学习主题", color = Accent, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            Text("从一个你想弄懂的问题开始，让 AI 老师和同学陪你探索。", color = Ink, lineHeight = 23.sp)
            Spacer(Modifier.height(18.dp))
            Button(onClick = { }, modifier = Modifier.fillMaxWidth()) {
                Text("开始创建")
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    Text("最近学习", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Ink)
    Spacer(Modifier.height(10.dp))
    EmptyState("这里会显示你最近创建或继续学习的课程。")
}

@Composable
private fun LibraryScreen() {
    Text("课程库", fontSize = 27.sp, fontWeight = FontWeight.SemiBold, color = Ink)
    Spacer(Modifier.height(8.dp))
    Text("保存、整理并继续你的互动课程。", color = Muted)
    Spacer(Modifier.height(20.dp))
    EmptyState("课程生成后会保存在本机，并出现在这里。")
}

@Composable
private fun EmptyState(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.White
    ) {
        Text(message, modifier = Modifier.padding(18.dp), color = Muted, lineHeight = 22.sp)
    }
}
