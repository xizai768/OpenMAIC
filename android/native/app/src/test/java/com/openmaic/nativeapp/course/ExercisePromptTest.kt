package com.openmaic.nativeapp.course

import com.openmaic.nativeapp.data.ChapterEntity
import com.openmaic.nativeapp.data.CourseEntity
import org.junit.Assert.assertTrue
import org.junit.Test

class ExercisePromptTest {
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
    fun userPromptCarriesChapterContext() {
        val prompt = ExercisePrompt.user(course(), chapter(), 0)

        assertTrue(prompt.contains("量子力学"))
        assertTrue(prompt.contains("数学基础"))
        assertTrue(prompt.contains("理解希尔伯特空间"))
    }

    @Test
    fun promptsRequireJson() {
        assertTrue(ExercisePrompt.SYSTEM.contains("JSON"))
        assertTrue(ExercisePrompt.SYSTEM.contains("answerIndex"))
        assertTrue(ExercisePrompt.gradeSystem().contains("correct"))
    }

    @Test
    fun gradeUserCarriesAnswer() {
        val prompt = ExercisePrompt.gradeUser("什么是惯性", "物体保持运动状态的性质", "物体不受力时会保持原有状态")

        assertTrue(prompt.contains("什么是惯性"))
        assertTrue(prompt.contains("参考答案"))
        assertTrue(prompt.contains("物体不受力时会保持原有状态"))
    }
}
