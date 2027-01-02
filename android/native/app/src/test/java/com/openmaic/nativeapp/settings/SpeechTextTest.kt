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
}
