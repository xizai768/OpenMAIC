package com.openmaic.nativeapp.settings

/**
 * Decides what background saves may write. Ordinary edits (name, avatar,
 * style, rate, pitch and so on) must survive even while the user is still
 * setting up a custom voice. An unusable custom voice must not replace the
 * last working voice selection: activating a custom voice needs a voice ID
 * and a stored Fish Audio key (or an already-active custom voice), and an
 * incomplete clone keeps the previous voice mode and voice ID. The voice ID
 * itself is preserved so a later key save can enable it without re-cloning.
 *
 * A generic TTS service has the same protection: a draft becomes active only
 * when its base URL resolves. If an already-active generic service is edited
 * into an invalid state, the previous endpoint fields stay active until the
 * draft is valid again.
 */
object TeacherAutoSave {
    fun prepare(
        draft: TeacherProfile,
        persisted: TeacherProfile,
        hasFishKey: Boolean,
    ): TeacherProfile {
        val clean = draft.normalized()
        if (clean.usesExternalVoice) {
            if (ExternalTtsEndpoint.resolve(clean.externalTtsBaseUrl) != null) return clean
            if (persisted.usesExternalVoice) {
                return clean.copy(
                    voiceMode = TeacherVoiceModes.EXTERNAL,
                    externalTtsBaseUrl = persisted.externalTtsBaseUrl,
                    externalTtsModel = persisted.externalTtsModel,
                    externalTtsVoice = persisted.externalTtsVoice,
                    externalTtsFormat = persisted.externalTtsFormat,
                )
            }
            return clean.copy(voiceMode = persisted.voiceMode)
        }
        if (!clean.usesCustomVoice) return clean
        val hasVoiceId = clean.customVoiceId.isNotBlank()
        val wasCustom = persisted.usesCustomVoice && persisted.customVoiceId.isNotBlank()
        if (hasVoiceId && (hasFishKey || wasCustom)) return clean
        val keepCustom = wasCustom
        return clean.copy(
            voiceMode = if (keepCustom) TeacherVoiceModes.CUSTOM else persisted.voiceMode,
            customVoiceId = if (hasVoiceId) clean.customVoiceId else persisted.customVoiceId,
        )
    }
}
