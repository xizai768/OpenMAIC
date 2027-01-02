package com.openmaic.nativeapp.settings

object TeacherDefaults {
    const val NAME = "小艾老师"
    const val STYLE_KEY = "gentle"
    const val AVATAR_PRESET = "owl"
    const val CUSTOM_PROMPT = ""
    const val VOICE_NAME = ""
    const val VOICE_RATE = 1.0f
    const val VOICE_PITCH = 1.0f
    const val AUTO_SPEAK = false
    const val VOICE_MODE = TeacherVoiceModes.SYSTEM
    const val CUSTOM_VOICE_ID = ""
    const val CUSTOM_VOICE_TITLE = ""
    const val CUSTOM_VOICE_MODEL = FishAudioClient.MODEL_FREE
    const val EXTERNAL_TTS_BASE_URL = ""
    const val EXTERNAL_TTS_MODEL = ""
    const val EXTERNAL_TTS_VOICE = ""
    const val EXTERNAL_TTS_FORMAT = ExternalTtsFormats.MP3
}

object TeacherVoiceModes {
    const val SYSTEM = "system"
    const val CUSTOM = "custom"
    const val EXTERNAL = "external"

    fun normalize(value: String): String = when (value.trim()) {
        CUSTOM -> CUSTOM
        EXTERNAL -> EXTERNAL
        else -> SYSTEM
    }
}

data class TeacherStyle(
    val key: String,
    val label: String,
    val instruction: String,
)

object TeacherStyles {
    val all = listOf(
        TeacherStyle(
            key = "gentle",
            label = "耐心引导",
            instruction = "语气温和耐心，多鼓励，把难点拆成小步骤。",
        ),
        TeacherStyle(
            key = "rigorous",
            label = "严谨清晰",
            instruction = "表述准确严谨，先定义再推理，重视逻辑和证据。",
        ),
        TeacherStyle(
            key = "lively",
            label = "轻松活泼",
            instruction = "语气轻松幽默，多用生活化例子和类比，但不牺牲准确性。",
        ),
        TeacherStyle(
            key = "concise",
            label = "简洁高效",
            instruction = "直接讲重点，少寒暄，用短句和要点推进。",
        ),
    )

    fun find(key: String): TeacherStyle =
        all.firstOrNull { it.key == key } ?: all.first()
}

data class TeacherAvatarPreset(
    val id: String,
    val label: String,
    val emoji: String,
    val color: Long,
)

object TeacherAvatars {
    val all = listOf(
        TeacherAvatarPreset("owl", "猫头鹰", "🦉", 0xFFE7F1EF),
        TeacherAvatarPreset("fox", "小狐狸", "🦊", 0xFFFFE8D6),
        TeacherAvatarPreset("panda", "熊猫", "🐼", 0xFFE9ECEF),
        TeacherAvatarPreset("robot", "机器人", "🤖", 0xFFE3EAF7),
        TeacherAvatarPreset("teacher", "老师", "🧑‍🏫", 0xFFF2E7F7),
    )

    fun find(id: String): TeacherAvatarPreset =
        all.firstOrNull { it.id == id } ?: all.first()
}

/**
 * User-defined teacher persona. Appearance and speech preferences live here so
 * both the settings UI and the classroom prompts read one source of truth.
 */
data class TeacherProfile(
    val name: String = TeacherDefaults.NAME,
    val styleKey: String = TeacherDefaults.STYLE_KEY,
    val customPrompt: String = TeacherDefaults.CUSTOM_PROMPT,
    val avatarPreset: String = TeacherDefaults.AVATAR_PRESET,
    val avatarImage: String = "",
    val voiceName: String = TeacherDefaults.VOICE_NAME,
    val voiceRate: Float = TeacherDefaults.VOICE_RATE,
    val voicePitch: Float = TeacherDefaults.VOICE_PITCH,
    val autoSpeak: Boolean = TeacherDefaults.AUTO_SPEAK,
    val voiceMode: String = TeacherDefaults.VOICE_MODE,
    val customVoiceId: String = TeacherDefaults.CUSTOM_VOICE_ID,
    val customVoiceTitle: String = TeacherDefaults.CUSTOM_VOICE_TITLE,
    val customVoiceModel: String = TeacherDefaults.CUSTOM_VOICE_MODEL,
    val externalTtsBaseUrl: String = TeacherDefaults.EXTERNAL_TTS_BASE_URL,
    val externalTtsModel: String = TeacherDefaults.EXTERNAL_TTS_MODEL,
    val externalTtsVoice: String = TeacherDefaults.EXTERNAL_TTS_VOICE,
    val externalTtsFormat: String = TeacherDefaults.EXTERNAL_TTS_FORMAT,
) {
    val displayName: String
        get() = name.trim().replace(Regex("[\\r\\n]+"), " ").ifBlank { TeacherDefaults.NAME }.take(30)

    val style: TeacherStyle
        get() = TeacherStyles.find(styleKey)

    val avatar: TeacherAvatarPreset
        get() = TeacherAvatars.find(avatarPreset)

    val customInstruction: String
        get() = customPrompt.trim().replace(Regex("[\\r\\n]+"), " ").take(200)

    val usesCustomVoice: Boolean
        get() = voiceMode == TeacherVoiceModes.CUSTOM

    val usesExternalVoice: Boolean
        get() = voiceMode == TeacherVoiceModes.EXTERNAL

    val usesRemoteVoice: Boolean
        get() = usesCustomVoice || usesExternalVoice

    fun normalized(): TeacherProfile = copy(
        name = displayName,
        styleKey = style.key,
        customPrompt = customInstruction,
        avatarPreset = avatar.id,
        voiceName = voiceName.trim().take(160),
        voiceRate = voiceRate.coerceIn(0.5f, 2.0f),
        voicePitch = voicePitch.coerceIn(0.5f, 2.0f),
        voiceMode = TeacherVoiceModes.normalize(voiceMode),
        customVoiceId = customVoiceId.trim().take(160),
        customVoiceTitle = customVoiceTitle.trim().replace(Regex("[\\r\\n]+"), " ").take(40),
        customVoiceModel = if (customVoiceModel.trim() == FishAudioClient.MODEL_STANDARD) {
            FishAudioClient.MODEL_STANDARD
        } else {
            FishAudioClient.MODEL_FREE
        },
        externalTtsBaseUrl = externalTtsBaseUrl.trim().take(2048),
        externalTtsModel = externalTtsModel.trim().take(200),
        externalTtsVoice = externalTtsVoice.trim().take(200),
        externalTtsFormat = ExternalTtsFormats.normalize(externalTtsFormat),
    )
}
