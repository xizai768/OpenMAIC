package com.openmaic.nativeapp.settings

/**
 * Decides what background saves may write. Ordinary edits (name, avatar,
 * style, rate, pitch and so on) must survive even while the user is still
 * setting up a custom voice. An unusable custom voice must not replace the
 * last working voice selection: activating a custom voice needs a voice ID
 * and a stored Fish Audio key (or an already-active custom voice), and an
 * incomplete clone keeps the previous voice mode and voice ID. The voice ID
 * itself is preserved so a later key save can enable it without re-cloning.
 */
object TeacherAutoSave {
    fun prepare(
        draft: TeacherProfile,
        persisted: TeacherProfile,
        hasFishKey: Boolean,
    ): TeacherProfile {
        val clean = draft.normalized()
        if (!clean.usesCustomVoice) return clean
        val hasVoiceId = clean.customVoiceId.isNotBlank()
        val wasCustom = persisted.usesCustomVoice && persisted.customVoiceId.isNotBlank()
        if (hasVoiceId && (hasFishKey || wasCustom)) return clean
        val keepCustom = wasCustom
        return clean.copy(
            voiceMode = if (keepCustom) TeacherVoiceModes.CUSTOM else TeacherVoiceModes.SYSTEM,
            customVoiceId = if (hasVoiceId) clean.customVoiceId else persisted.customVoiceId,
        )
    }
}
