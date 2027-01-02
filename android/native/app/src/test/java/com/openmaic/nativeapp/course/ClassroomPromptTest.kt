package com.openmaic.nativeapp.course

import com.openmaic.nativeapp.data.ChapterEntity
import com.openmaic.nativeapp.data.CourseEntity
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassroomPromptTest {
    private fun course() = CourseEntity(
        id = "c",
        title = "量子力学",
        topic = "量子力学理论",
        goal = "能解题",
        level = "挑战",
        createdAt = 0,
        updatedAt = 0,
    )

    private fun chapter() = ChapterEntity(
        id = "ch",
        courseId = "c",
        orderIndex = 0,
        title = "数学基础",
        objectives = listOf("理解希尔伯特空间"),
    )

    @Test
    fun systemPromptCarriesChapterContext() {
        val prompt = ClassroomPrompt.system(course(), chapter(), 0, 2)

        assertTrue(prompt.contains("量子力学"))
        assertTrue(prompt.contains("数学基础"))
        assertTrue(prompt.contains("理解希尔伯特空间"))
        assertTrue(prompt.contains("第 1 章 / 共 2 章"))
        assertTrue(prompt.contains("等待学习者回答"))
    }

    @Test
    fun openingInstructionAsksForExplanationAndQuestion() {
        assertTrue(ClassroomPrompt.OPENING_INSTRUCTION.contains("问题"))
    }
}
