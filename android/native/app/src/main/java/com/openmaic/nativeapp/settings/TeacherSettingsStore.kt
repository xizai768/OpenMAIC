package com.openmaic.nativeapp.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.teacherSettingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "teacher_settings")

/** Non-sensitive teacher persona and system TTS preferences. */
class TeacherSettingsStore(private val context: Context) {
    private val dataStore get() = context.teacherSettingsDataStore

    val settings: Flow<TeacherProfile> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            TeacherProfile(
                name = prefs[Keys.NAME] ?: TeacherDefaults.NAME,
                styleKey = prefs[Keys.STYLE] ?: TeacherDefaults.STYLE_KEY,
                customPrompt = prefs[Keys.CUSTOM_PROMPT] ?: TeacherDefaults.CUSTOM_PROMPT,
                avatarPreset = prefs[Keys.AVATAR_PRESET] ?: TeacherDefaults.AVATAR_PRESET,
                avatarImage = prefs[Keys.AVATAR_IMAGE].orEmpty(),
                voiceName = prefs[Keys.VOICE_NAME] ?: TeacherDefaults.VOICE_NAME,
                voiceRate = prefs[Keys.VOICE_RATE] ?: TeacherDefaults.VOICE_RATE,
                voicePitch = prefs[Keys.VOICE_PITCH] ?: TeacherDefaults.VOICE_PITCH,
                autoSpeak = prefs[Keys.AUTO_SPEAK] ?: TeacherDefaults.AUTO_SPEAK,
                voiceMode = prefs[Keys.VOICE_MODE] ?: TeacherDefaults.VOICE_MODE,
                customVoiceId = prefs[Keys.CUSTOM_VOICE_ID] ?: TeacherDefaults.CUSTOM_VOICE_ID,
                customVoiceTitle = prefs[Keys.CUSTOM_VOICE_TITLE] ?: TeacherDefaults.CUSTOM_VOICE_TITLE,
                customVoiceModel = prefs[Keys.CUSTOM_VOICE_MODEL] ?: TeacherDefaults.CUSTOM_VOICE_MODEL,
                externalTtsBaseUrl = prefs[Keys.EXTERNAL_TTS_BASE_URL]
                    ?: TeacherDefaults.EXTERNAL_TTS_BASE_URL,
                externalTtsModel = prefs[Keys.EXTERNAL_TTS_MODEL]
                    ?: TeacherDefaults.EXTERNAL_TTS_MODEL,
                externalTtsVoice = prefs[Keys.EXTERNAL_TTS_VOICE]
                    ?: TeacherDefaults.EXTERNAL_TTS_VOICE,
                externalTtsFormat = prefs[Keys.EXTERNAL_TTS_FORMAT]
                    ?: TeacherDefaults.EXTERNAL_TTS_FORMAT,
            ).normalized()
        }

    suspend fun save(profile: TeacherProfile) = withContext(Dispatchers.IO) {
        val clean = profile.normalized()
        dataStore.edit { prefs ->
            prefs[Keys.NAME] = clean.name
            prefs[Keys.STYLE] = clean.styleKey
            prefs[Keys.CUSTOM_PROMPT] = clean.customPrompt
            prefs[Keys.AVATAR_PRESET] = clean.avatarPreset
            prefs[Keys.AVATAR_IMAGE] = clean.avatarImage
            prefs[Keys.VOICE_NAME] = clean.voiceName
            prefs[Keys.VOICE_RATE] = clean.voiceRate
            prefs[Keys.VOICE_PITCH] = clean.voicePitch
            prefs[Keys.AUTO_SPEAK] = clean.autoSpeak
            prefs[Keys.VOICE_MODE] = clean.voiceMode
            prefs[Keys.CUSTOM_VOICE_ID] = clean.customVoiceId
            prefs[Keys.CUSTOM_VOICE_TITLE] = clean.customVoiceTitle
            prefs[Keys.CUSTOM_VOICE_MODEL] = clean.customVoiceModel
            prefs[Keys.EXTERNAL_TTS_BASE_URL] = clean.externalTtsBaseUrl
            prefs[Keys.EXTERNAL_TTS_MODEL] = clean.externalTtsModel
            prefs[Keys.EXTERNAL_TTS_VOICE] = clean.externalTtsVoice
            prefs[Keys.EXTERNAL_TTS_FORMAT] = clean.externalTtsFormat
        }
    }

    private object Keys {
        val NAME = stringPreferencesKey("teacher_name")
        val STYLE = stringPreferencesKey("teacher_style")
        val CUSTOM_PROMPT = stringPreferencesKey("teacher_custom_prompt")
        val AVATAR_PRESET = stringPreferencesKey("teacher_avatar_preset")
        val AVATAR_IMAGE = stringPreferencesKey("teacher_avatar_image")
        val VOICE_NAME = stringPreferencesKey("teacher_voice_name")
        val VOICE_RATE = floatPreferencesKey("teacher_voice_rate")
        val VOICE_PITCH = floatPreferencesKey("teacher_voice_pitch")
        val AUTO_SPEAK = booleanPreferencesKey("teacher_auto_speak")
        val VOICE_MODE = stringPreferencesKey("teacher_voice_mode")
        val CUSTOM_VOICE_ID = stringPreferencesKey("teacher_custom_voice_id")
        val CUSTOM_VOICE_TITLE = stringPreferencesKey("teacher_custom_voice_title")
        val CUSTOM_VOICE_MODEL = stringPreferencesKey("teacher_custom_voice_model")
        val EXTERNAL_TTS_BASE_URL = stringPreferencesKey("teacher_external_tts_base_url")
        val EXTERNAL_TTS_MODEL = stringPreferencesKey("teacher_external_tts_model")
        val EXTERNAL_TTS_VOICE = stringPreferencesKey("teacher_external_tts_voice")
        val EXTERNAL_TTS_FORMAT = stringPreferencesKey("teacher_external_tts_format")
    }
}
