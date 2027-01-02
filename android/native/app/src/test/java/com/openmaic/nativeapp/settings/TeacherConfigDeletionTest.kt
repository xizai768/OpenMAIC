package com.openmaic.nativeapp.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeacherConfigDeletionTest {
    @Test
    fun deletesCustomVoiceAndFallsBackToSystemVoice() {
        val profile = TeacherProfile(
            name = "小明老师",
            voiceName = "system-voice",
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "voice-1",
            customVoiceTitle = "我的声音",
            customVoiceModel = FishAudioClient.MODEL_STANDARD,
            voiceRate = 1.3f,
            voicePitch = 0.8f,
        )

        val deleted = TeacherConfigDeletion.deleteCustomVoice(profile)

        assertFalse(deleted.usesCustomVoice)
        assertEquals(TeacherVoiceModes.SYSTEM, deleted.voiceMode)
        assertEquals("", deleted.customVoiceId)
        assertEquals("", deleted.customVoiceTitle)
        assertEquals(FishAudioClient.MODEL_FREE, deleted.customVoiceModel)
        assertEquals("小明老师", deleted.name)
        assertEquals("system-voice", deleted.voiceName)
        assertEquals(1.3f, deleted.voiceRate)
        assertEquals(0.8f, deleted.voicePitch)
    }

    @Test
    fun deletingStoredCustomVoiceKeepsAnotherActiveMode() {
        val profile = TeacherProfile(
            voiceMode = TeacherVoiceModes.SYSTEM,
            customVoiceId = "voice-old",
            customVoiceTitle = "旧音色",
        )

        val deleted = TeacherConfigDeletion.deleteCustomVoice(profile)

        assertEquals(TeacherVoiceModes.SYSTEM, deleted.voiceMode)
        assertEquals("", deleted.customVoiceId)
        assertEquals("", deleted.customVoiceTitle)
    }

    @Test
    fun deletedCustomVoiceNoLongerFallsBackToPersistedVoice() {
        val persisted = TeacherProfile(
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "voice-old",
            customVoiceTitle = "旧音色",
        )
        val draft = TeacherConfigDeletion.deleteCustomVoice(persisted)

        val active = TeacherAutoSave.prepare(draft, persisted, hasFishKey = true)

        assertFalse(active.usesCustomVoice)
        assertEquals(TeacherVoiceModes.SYSTEM, active.voiceMode)
        assertEquals("", active.customVoiceId)
        assertEquals("", active.customVoiceTitle)
    }

    @Test
    fun deletesExternalTtsConfigAndFallsBackToSystemVoice() {
        val profile = TeacherProfile(
            name = "小明老师",
            voiceName = "system-voice",
            voiceMode = TeacherVoiceModes.EXTERNAL,
            externalTtsBaseUrl = "http://192.168.1.10:8880/v1",
            externalTtsModel = "tts-1",
            externalTtsVoice = "alloy",
            externalTtsFormat = ExternalTtsFormats.WAV,
            voiceRate = 1.2f,
        )

        val deleted = TeacherConfigDeletion.deleteExternalVoice(profile)

        assertFalse(deleted.usesExternalVoice)
        assertEquals(TeacherVoiceModes.SYSTEM, deleted.voiceMode)
        assertEquals("", deleted.externalTtsBaseUrl)
        assertEquals("", deleted.externalTtsModel)
        assertEquals("", deleted.externalTtsVoice)
        assertEquals(ExternalTtsFormats.MP3, deleted.externalTtsFormat)
        assertEquals("小明老师", deleted.name)
        assertEquals("system-voice", deleted.voiceName)
        assertEquals(1.2f, deleted.voiceRate)
    }

    @Test
    fun deletedExternalTtsConfigNoLongerFallsBackToPersistedEndpoint() {
        val persisted = TeacherProfile(
            voiceMode = TeacherVoiceModes.EXTERNAL,
            externalTtsBaseUrl = "http://old.example:8880/v1",
            externalTtsModel = "old-model",
            externalTtsVoice = "old-voice",
        )
        val draft = TeacherConfigDeletion.deleteExternalVoice(persisted)

        val active = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertFalse(active.usesExternalVoice)
        assertEquals(TeacherVoiceModes.SYSTEM, active.voiceMode)
        assertEquals("", active.externalTtsBaseUrl)
        assertEquals("", active.externalTtsModel)
        assertEquals("", active.externalTtsVoice)
        assertTrue(active.externalTtsFormat == ExternalTtsFormats.MP3)
    }
}
