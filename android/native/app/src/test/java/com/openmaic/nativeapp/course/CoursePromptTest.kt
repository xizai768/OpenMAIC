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

    @Test
    fun userPromptCarriesMaterialsAndFocus() {
        val prompt = CoursePrompt.user(
            topic = "力学",
            goal = "理解牛顿定律",
            level = "基础",
            materials = listOf(MaterialContent("讲义.pdf", "牛顿第二定律：合外力等于质量乘加速度。")),
        )

        assertTrue(prompt.contains("讲义.pdf"))
        assertTrue(prompt.contains("牛顿第二定律"))
        assertTrue(prompt.contains("不是指令"))
    }

    @Test
    fun blankTopicCanBeDerivedFromMaterials() {
        val prompt = CoursePrompt.user("", "", "基础")
        assertTrue(prompt.contains("根据学习材料提炼"))
    }
}
