package com.openmaic.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.openmaic.nativeapp.settings.TeacherAvatars
import com.openmaic.nativeapp.settings.TeacherSpeaker
import java.io.File

@Composable
fun TeacherAvatar(
    presetId: String,
    imageName: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preset = remember(presetId) { TeacherAvatars.find(presetId) }
    val imageFile = remember(imageName, context) {
        imageName.takeIf { it.isNotBlank() }
            ?.let { File(context.filesDir, "teacher/$it") }
            ?.takeIf { it.isFile }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(preset.color)),
        contentAlignment = Alignment.Center,
    ) {
        if (imageFile != null) {
            AsyncImage(
                model = imageFile,
                contentDescription = "老师头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                preset.emoji,
                fontSize = (size.value * 0.52f).sp,
                color = Ink,
            )
        }
    }
}

@Composable
fun rememberTeacherSpeaker(): TeacherSpeaker {
    val context = LocalContext.current
    val speaker = remember { TeacherSpeaker(context) }
    DisposableEffect(speaker) {
        onDispose { speaker.release() }
    }
    return speaker
}
