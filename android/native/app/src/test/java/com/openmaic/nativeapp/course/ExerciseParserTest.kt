package com.openmaic.nativeapp.course

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExercisePlanParserTest {
    @Test
    fun parsesChoiceAndShort() {
        val raw = """{"exercises":[{"type":"choice","question":"Q1","options":["A","B","C","D"],"answerIndex":2,"explanation":"why"},{"type":"short","question":"Q2","referenceAnswer":"ref","explanation":"why2"}]}"""

        val items = ExercisePlanParser.parse(raw).getOrThrow()

        assertEquals(2, items.size)
        assertEquals(ExerciseItem.TYPE_CHOICE, items[0].type)
        assertEquals(2, items[0].answerIndex)
        assertEquals("C", items[0].referenceAnswer)
        assertEquals(ExerciseItem.TYPE_SHORT, items[1].type)
        assertEquals(-1, items[1].answerIndex)
        assertTrue(items[1].options.isEmpty())
    }

    @Test
    fun extractsJsonFromFence() {
        val raw = "好的：\n```json\n{\"exercises\":[{\"type\":\"short\",\"question\":\"Q\",\"referenceAnswer\":\"R\"}]}\n```"

        assertEquals(1, ExercisePlanParser.parse(raw).getOrThrow().size)
    }

    @Test
    fun rejectsBadInputs() {
        assertTrue(ExercisePlanParser.parse("no json").isFailure)
        assertTrue(ExercisePlanParser.parse("""{"exercises":[]}""").isFailure)
        assertTrue(
            ExercisePlanParser.parse(
                """{"exercises":[{"type":"choice","question":"Q","options":["A","B"],"answerIndex":5}]}""",
            ).isFailure,
        )
        assertTrue(
            ExercisePlanParser.parse(
                """{"exercises":[{"type":"choice","question":"Q","options":["A"],"answerIndex":0}]}""",
            ).isFailure,
        )
        assertTrue(ExercisePlanParser.parse("""{"exercises":[{"type":"short","question":"Q"}]}""").isFailure)
        assertTrue(
            ExercisePlanParser.parse(
                """{"exercises":[{"type":"essay","question":"Q","referenceAnswer":"R"}]}""",
            ).isFailure,
        )
        assertTrue(
            ExercisePlanParser.parse(
                """{"exercises":[{"type":"choice","question":"Q","options":["A",""],"answerIndex":0}]}""",
            ).isFailure,
        )
    }

    @Test
    fun trimsQuestionAndOptions() {
        val raw = """{"exercises":[{"type":"choice","question":" Q ","options":[" A "," B "],"answerIndex":1}]}"""

        val item = ExercisePlanParser.parse(raw).getOrThrow()[0]

        assertEquals("Q", item.question)
        assertEquals("B", item.referenceAnswer)
        assertEquals("", item.explanation)
    }
}

class GradeParserTest {
    @Test
    fun parsesGrade() {
        val grade = GradeParser.parse("""{"correct":true,"feedback":" 不错 "}""").getOrThrow()

        assertTrue(grade.correct)
        assertEquals("不错", grade.feedback)
    }

    @Test
    fun parsesFromFenceAndRejectsMissingCorrect() {
        val grade = GradeParser.parse("```json\n{\"correct\":false,\"feedback\":\"缺一步\"}\n```").getOrThrow()

        assertFalse(grade.correct)
        assertEquals("缺一步", grade.feedback)
        assertTrue(GradeParser.parse("""{"feedback":"x"}""").isFailure)
        assertTrue(GradeParser.parse("not json").isFailure)
    }
}
