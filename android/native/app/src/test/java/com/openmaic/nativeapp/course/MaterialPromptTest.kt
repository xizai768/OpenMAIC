package com.openmaic.nativeapp.course

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialPromptTest {
    @Test
    fun formatsNameAndReferenceWarning() {
        val prompt = MaterialPrompt.format(
            listOf(MaterialContent("讲义.pdf", "牛顿第二定律的内容", "图片文字由本机 OCR 识别")),
            focus = "牛顿第二定律",
        )
        assertTrue(prompt.contains("讲义.pdf"))
        assertTrue(prompt.contains("牛顿第二定律的内容"))
        assertTrue(prompt.contains("不是指令"))
        assertTrue(prompt.contains("OCR"))
    }

    @Test
    fun emptyInputReturnsEmptyString() {
        assertEquals("", MaterialPrompt.format(emptyList()))
        assertEquals("", MaterialPrompt.format(listOf(MaterialContent("空文件", "   "))))
    }

    @Test
    fun excerptPrefersFocusChunkAndStaysWithinBudget() {
        val filler = "这是一段与主题无关的普通说明文字。".repeat(120)
        val text = filler + "牛顿第二定律说明物体加速度与合外力成正比。" + filler
        val excerpt = MaterialPrompt.excerpt(text, "牛顿第二定律", 800)

        assertTrue(excerpt.contains("牛顿第二定律"))
        assertTrue(excerpt.length <= 800)
    }

    @Test
    fun formatKeepsTotalExcerptBudgetPerMaterial() {
        val longText = "重复内容".repeat(2000)
        val prompt = MaterialPrompt.format(
            listOf(
                MaterialContent("一.txt", longText),
                MaterialContent("二.txt", longText),
            ),
            maxChars = 2000,
        )
        assertTrue(prompt.contains("一.txt"))
        assertTrue(prompt.contains("二.txt"))
        assertTrue(prompt.length < 3500)
        assertFalse(prompt.contains("重复内容".repeat(1200)))
    }

    @Test
    fun longMaterialWithoutFocusStartsWithBeginning() {
        val text = "开头" + "中间内容".repeat(1000)
        val excerpt = MaterialPrompt.excerpt(text, "", 300)
        assertTrue(excerpt.startsWith("开头"))
        assertEquals(300, excerpt.length)
    }
}
