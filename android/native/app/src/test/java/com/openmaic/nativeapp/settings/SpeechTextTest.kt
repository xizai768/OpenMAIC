package com.openmaic.nativeapp.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
    @Test
    fun removesMarkdownFormatting() {
        val cleaned = SpeechText.clean("## 标题\n\n**重点**：第一点\n- 列表项\n`代码`")
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("##"))
        assertTrue(cleaned.contains("标题"))
        assertTrue(cleaned.contains("重点"))
        assertTrue(cleaned.contains("代码"))
    }

    @Test
    fun blankInputStaysBlank() {
        assertEquals("", SpeechText.clean("   \n  "))
    }

    @Test
    fun chunksLongTextAtSentenceBoundaries() {
        val text = "第一句话。".repeat(20)
        val chunks = SpeechText.chunks(text, maxChars = 30)

        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 30 })
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.dropLast(1).all { it.endsWith("。") })
    }

    @Test
    fun chunksEnglishTextAtSpacesAndKeepsShortTextWhole() {
        val text = "This is a long English sentence that should be split at word boundaries."
        val chunks = SpeechText.chunks(text, maxChars = 32)

        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 32 })
        assertTrue(chunks.none { it.startsWith(" ") || it.endsWith(" ") })
        assertEquals(text, chunks.joinToString(" "))
        assertEquals(listOf("短句"), SpeechText.chunks("  短句  ", maxChars = 100))
        assertEquals(emptyList<String>(), SpeechText.chunks("   ", maxChars = 100))
    }

    @Test
    fun profileNormalizesLimitsAndDefaults() {
        val profile = TeacherProfile(
            name = "  ",
            customPrompt = "a".repeat(300),
            voiceRate = 9f,
            voicePitch = 0.1f,
        ).normalized()
        assertEquals(TeacherDefaults.NAME, profile.name)
        assertEquals(200, profile.customPrompt.length)
        assertEquals(2.0f, profile.voiceRate)
        assertEquals(0.5f, profile.voicePitch)
    }

    @Test
    fun profileNormalizesCustomVoiceFields() {
        val profile = TeacherProfile(
            voiceMode = "custom",
            customVoiceId = "  voice-123  ",
            customVoiceTitle = "  纳西妲\n老师  ",
            customVoiceModel = "s3-pro",
        ).normalized()

        assertTrue(profile.usesCustomVoice)
        assertEquals("voice-123", profile.customVoiceId)
        assertEquals("纳西妲 老师", profile.customVoiceTitle)
        assertEquals("s3-pro", profile.customVoiceModel)
    }

    @Test
    fun profileFallsBackToSystemVoiceForUnknownModeAndModel() {
        val profile = TeacherProfile(
            voiceMode = "unknown",
            customVoiceModel = "unknown",
        ).normalized()

        assertFalse(profile.usesCustomVoice)
        assertEquals("s3-pro-free", profile.customVoiceModel)
    }
}
