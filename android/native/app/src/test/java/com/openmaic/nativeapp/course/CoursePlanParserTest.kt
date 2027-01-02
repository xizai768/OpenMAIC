package com.openmaic.nativeapp.course

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoursePlanParserTest {
    @Test
    fun parsesValidPlan() {
        val raw = """{"title":"力与运动","chapters":[{"title":"牛顿第一定律","objectives":["理解惯性","举例说明"]},{"title":"牛顿第二定律","objectives":["写出公式"]}]}"""

        val plan = CoursePlanParser.parse(raw).getOrThrow()

        assertEquals("力与运动", plan.title)
        assertEquals(2, plan.chapters.size)
        assertEquals("牛顿第一定律", plan.chapters[0].title)
        assertEquals(listOf("理解惯性", "举例说明"), plan.chapters[0].objectives)
    }

    @Test
    fun extractsJsonFromCodeFenceAndProse() {
        val raw = "好的，这是课程：\n```json\n{\"title\":\"T\",\"chapters\":[{\"title\":\"C\",\"objectives\":[\"O\"]}]}\n```\n希望有帮助"

        val plan = CoursePlanParser.parse(raw).getOrThrow()

        assertEquals("T", plan.title)
    }

    @Test
    fun trimsAndDropsEmptyObjectives() {
        val raw = """{"title":" T ","chapters":[{"title":" C ","objectives":["  A  ","", "  "]}]}"""

        val plan = CoursePlanParser.parse(raw).getOrThrow()

        assertEquals("T", plan.title)
        assertEquals("C", plan.chapters[0].title)
        assertEquals(listOf("A"), plan.chapters[0].objectives)
    }

    @Test
    fun rejectsNonJson() {
        assertTrue(CoursePlanParser.parse("抱歉，我不能这样做").isFailure)
    }

    @Test
    fun rejectsMissingTitle() {
        assertTrue(CoursePlanParser.parse("""{"chapters":[{"title":"C"}]}""").isFailure)
    }

    @Test
    fun rejectsEmptyChapters() {
        assertTrue(CoursePlanParser.parse("""{"title":"T","chapters":[]}""").isFailure)
    }

    @Test
    fun rejectsChapterWithoutTitle() {
        assertTrue(CoursePlanParser.parse("""{"title":"T","chapters":[{"title":""}]}""").isFailure)
    }

    @Test
    fun capsObjectivesAndRejectsTooManyChapters() {
        val many = (1..20).joinToString(",") { """{"title":"C$it","objectives":["O"]}""" }
        assertTrue(CoursePlanParser.parse("""{"title":"T","chapters":[$many]}""").isFailure)

        val objectives = (1..10).joinToString(",") { "\"O$it\"" }
        val plan = CoursePlanParser.parse(
            """{"title":"T","chapters":[{"title":"C","objectives":[$objectives]}]}""",
        ).getOrThrow()
        assertEquals(6, plan.chapters[0].objectives.size)
    }
}
