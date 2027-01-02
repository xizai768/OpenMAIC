package com.openmaic.nativeapp.course

import com.openmaic.nativeapp.data.ChapterEntity
import com.openmaic.nativeapp.data.CourseEntity
import com.openmaic.nativeapp.provider.ChatMessage
import com.openmaic.nativeapp.provider.OpenAiCompatibleClient
import com.openmaic.nativeapp.provider.ProviderRequestException

class ExerciseGenerator(
    private val client: OpenAiCompatibleClient = OpenAiCompatibleClient(),
) {
    suspend fun generate(
        baseUrl: String,
        model: String,
        apiKey: String,
        course: CourseEntity,
        chapter: ChapterEntity,
        chapterIndex: Int,
        materials: List<MaterialContent> = emptyList(),
    ): List<ExerciseItem> {
        val content = client.chatCompletion(
            baseUrlInput = baseUrl,
            model = model,
            apiKey = apiKey,
            messages = listOf(
                ChatMessage("system", ExercisePrompt.SYSTEM),
                ChatMessage("user", ExercisePrompt.user(course, chapter, chapterIndex, materials)),
            ),
            temperature = 0.5,
        )
        return ExercisePlanParser.parse(content).getOrElse { error ->
            throw ProviderRequestException(
                "模型返回的练习题不可用：${error.message}",
                error.cause?.message?.take(200),
            )
        }
    }
}

class AnswerGrader(
    private val client: OpenAiCompatibleClient = OpenAiCompatibleClient(),
) {
    suspend fun grade(
        baseUrl: String,
        model: String,
        apiKey: String,
        question: String,
        referenceAnswer: String,
        learnerAnswer: String,
    ): GradeResult {
        val content = client.chatCompletion(
            baseUrlInput = baseUrl,
            model = model,
            apiKey = apiKey,
            messages = listOf(
                ChatMessage("system", ExercisePrompt.gradeSystem()),
                ChatMessage("user", ExercisePrompt.gradeUser(question, referenceAnswer, learnerAnswer)),
            ),
            temperature = 0.0,
        )
        return GradeParser.parse(content).getOrElse { error ->
            throw ProviderRequestException(
                "模型返回的批改结果不可用：${error.message}",
                error.cause?.message?.take(200),
            )
        }
    }
}
