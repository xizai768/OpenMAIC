package com.openmaic.nativeapp.settings

/**
 * Builds the profile produced by the explicit delete actions in Settings.
 * Deleting a remote voice configuration also falls back to the device voice so
 * the next reply never tries to use a removed provider.
 */
object TeacherConfigDeletion {
    fun deleteCustomVoice(profile: TeacherProfile): TeacherProfile =
        profile.copy(
            voiceMode = if (profile.usesCustomVoice) {
                TeacherVoiceModes.SYSTEM
            } else {
                profile.voiceMode
            },
            customVoiceId = TeacherDefaults.CUSTOM_VOICE_ID,
            customVoiceTitle = TeacherDefaults.CUSTOM_VOICE_TITLE,
            customVoiceModel = TeacherDefaults.CUSTOM_VOICE_MODEL,
        ).normalized()

    fun deleteExternalVoice(profile: TeacherProfile): TeacherProfile =
        profile.copy(
            voiceMode = if (profile.usesExternalVoice) {
                TeacherVoiceModes.SYSTEM
            } else {
                profile.voiceMode
            },
            externalTtsBaseUrl = TeacherDefaults.EXTERNAL_TTS_BASE_URL,
            externalTtsModel = TeacherDefaults.EXTERNAL_TTS_MODEL,
            externalTtsVoice = TeacherDefaults.EXTERNAL_TTS_VOICE,
            externalTtsFormat = TeacherDefaults.EXTERNAL_TTS_FORMAT,
        ).normalized()
}
