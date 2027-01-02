package com.openmaic.nativeapp.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeacherAutoSaveTest {
    @Test
    fun savesOrdinaryEditsWhileCustomVoiceSetupIsIncomplete() {
        val persisted = TeacherProfile()
        val draft = persisted.copy(
            name = "小明老师",
            avatarPreset = "fox",
            avatarImage = "avatar_1.img",
            styleKey = "lively",
            customPrompt = "多举例子",
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "",
            customVoiceTitle = "新录音",
            voiceRate = 1.3f,
            voicePitch = 0.8f,
            autoSpeak = true,
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertEquals("小明老师", saved.name)
        assertEquals("fox", saved.avatarPreset)
        assertEquals("avatar_1.img", saved.avatarImage)
        assertEquals("lively", saved.styleKey)
        assertEquals("多举例子", saved.customPrompt)
        assertEquals("新录音", saved.customVoiceTitle)
        assertEquals(1.3f, saved.voiceRate)
        assertEquals(0.8f, saved.voicePitch)
        assertTrue(saved.autoSpeak)
        assertFalse(saved.usesCustomVoice)
        assertEquals("", saved.customVoiceId)
    }

    @Test
    fun savesCompletedCloneAsActiveCustomVoice() {
        val persisted = TeacherProfile(voiceRate = 1.0f)
        val draft = persisted.copy(
            name = "小明老师",
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "voice-new",
            customVoiceTitle = "我的声音",
            voiceRate = 1.2f,
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = true)

        assertEquals("小明老师", saved.name)
        assertTrue(saved.usesCustomVoice)
        assertEquals("voice-new", saved.customVoiceId)
        assertEquals("我的声音", saved.customVoiceTitle)
        assertEquals(1.2f, saved.voiceRate)
    }

    @Test
    fun incompleteDraftPreservesPreviouslySavedCustomVoice() {
        val persisted = TeacherProfile(
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "voice-old",
            customVoiceTitle = "旧音色",
            voiceRate = 1.0f,
        )
        val draft = persisted.copy(
            customVoiceId = "",
            customVoiceTitle = "正在准备的新音色",
            voiceRate = 1.4f,
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertTrue(saved.usesCustomVoice)
        assertEquals("voice-old", saved.customVoiceId)
        assertEquals("正在准备的新音色", saved.customVoiceTitle)
        assertEquals(1.4f, saved.voiceRate)
    }

    @Test
    fun switchingToSystemVoiceKeepsClonedVoiceForLater() {
        val persisted = TeacherProfile(
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "voice-old",
            customVoiceTitle = "旧音色",
        )
        val draft = persisted.copy(
            voiceMode = TeacherVoiceModes.SYSTEM,
            voiceName = "system-voice",
            voiceRate = 0.7f,
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertFalse(saved.usesCustomVoice)
        assertEquals("voice-old", saved.customVoiceId)
        assertEquals("旧音色", saved.customVoiceTitle)
        assertEquals("system-voice", saved.voiceName)
        assertEquals(0.7f, saved.voiceRate)
    }

    @Test
    fun newClonedVoiceStaysInactiveUntilItsKeyIsStored() {
        val persisted = TeacherProfile()
        val draft = persisted.copy(
            name = "小明老师",
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "voice-new",
            customVoiceTitle = "我的声音",
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertEquals("小明老师", saved.name)
        assertFalse(saved.usesCustomVoice)
        assertEquals("voice-new", saved.customVoiceId)
        assertEquals("我的声音", saved.customVoiceTitle)
    }

    @Test
    fun savesCompletedGenericTtsConfigAsActive() {
        val persisted = TeacherProfile(voiceRate = 1.0f)
        val draft = persisted.copy(
            name = "小明老师",
            voiceMode = TeacherVoiceModes.EXTERNAL,
            externalTtsBaseUrl = "http://192.168.1.10:8880/v1",
            externalTtsModel = "tts-1",
            externalTtsVoice = "alloy",
            externalTtsFormat = "wav",
            voiceRate = 1.2f,
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertEquals("小明老师", saved.name)
        assertTrue(saved.usesExternalVoice)
        assertEquals("http://192.168.1.10:8880/v1", saved.externalTtsBaseUrl)
        assertEquals("tts-1", saved.externalTtsModel)
        assertEquals("alloy", saved.externalTtsVoice)
        assertEquals("wav", saved.externalTtsFormat)
        assertEquals(1.2f, saved.voiceRate)
    }

    @Test
    fun invalidGenericTtsUrlDoesNotReplaceCurrentVoice() {
        val persisted = TeacherProfile()
        val draft = persisted.copy(
            name = "小明老师",
            voiceMode = TeacherVoiceModes.EXTERNAL,
            externalTtsBaseUrl = "not-a-url",
            externalTtsModel = "tts-1",
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertEquals("小明老师", saved.name)
        assertEquals(TeacherVoiceModes.SYSTEM, saved.voiceMode)
        assertEquals("tts-1", saved.externalTtsModel)
    }

    @Test
    fun invalidGenericTtsEditKeepsPreviousEndpointActive() {
        val persisted = TeacherProfile(
            voiceMode = TeacherVoiceModes.EXTERNAL,
            externalTtsBaseUrl = "http://old.example:8880/v1",
            externalTtsModel = "old-model",
            externalTtsVoice = "old-voice",
            externalTtsFormat = "wav",
        )
        val draft = persisted.copy(
            name = "改名",
            externalTtsBaseUrl = "",
            externalTtsModel = "new-model",
            externalTtsVoice = "new-voice",
            externalTtsFormat = "mp3",
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertEquals("改名", saved.name)
        assertTrue(saved.usesExternalVoice)
        assertEquals("http://old.example:8880/v1", saved.externalTtsBaseUrl)
        assertEquals("old-model", saved.externalTtsModel)
        assertEquals("old-voice", saved.externalTtsVoice)
        assertEquals("wav", saved.externalTtsFormat)
    }

    @Test
    fun incompleteCloneKeepsActiveGenericTtsVoice() {
        val persisted = TeacherProfile(
            voiceMode = TeacherVoiceModes.EXTERNAL,
            externalTtsBaseUrl = "http://localhost:8880/v1",
            externalTtsModel = "tts-1",
            externalTtsVoice = "alloy",
        )
        val draft = persisted.copy(
            voiceMode = TeacherVoiceModes.CUSTOM,
            customVoiceId = "",
        )

        val saved = TeacherAutoSave.prepare(draft, persisted, hasFishKey = false)

        assertTrue(saved.usesExternalVoice)
        assertEquals("http://localhost:8880/v1", saved.externalTtsBaseUrl)
        assertEquals("tts-1", saved.externalTtsModel)
        assertEquals("alloy", saved.externalTtsVoice)
    }
}
