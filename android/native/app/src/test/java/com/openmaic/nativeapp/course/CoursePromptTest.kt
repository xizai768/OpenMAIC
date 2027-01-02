package com.openmaic.nativeapp.course

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoursePromptTest {
    @Test
    fun userPromptCarriesLearnerInput() {
        val prompt = CoursePrompt.user("牛顿定律", "能解题", "进阶")

        assertTrue(prompt.contains("牛顿定律"))
        assertTrue(prompt.contains("能解题"))
        assertTrue(prompt.contains("进阶"))
    }

    @Test
    fun systemPromptRequiresJsonAndExcludesLearnerInput() {
        assertTrue(CoursePrompt.SYSTEM.contains("JSON"))
        assertFalse(CoursePrompt.SYSTEM.contains("牛顿定律"))
    }
}
