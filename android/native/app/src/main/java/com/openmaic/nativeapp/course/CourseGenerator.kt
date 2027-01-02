package com.openmaic.nativeapp.course

import com.openmaic.nativeapp.provider.ChatMessage
import com.openmaic.nativeapp.provider.OpenAiCompatibleClient
import com.openmaic.nativeapp.provider.ProviderRequestException

class CourseGenerator(
    private val client: OpenAiCompatibleClient = OpenAiCompatibleClient(),
) {
    suspend fun generate(
        baseUrl: String,
        model: String,
        apiKey: String,
        topic: String,
        goal: String,
        level: String,
        materials: List<MaterialContent> = emptyList(),
    ): CoursePlan {
        val content = client.chatCompletion(
            baseUrlInput = baseUrl,
            model = model,
            apiKey = apiKey,
            messages = listOf(
                ChatMessage("system", CoursePrompt.SYSTEM),
                ChatMessage("user", CoursePrompt.user(topic, goal, level, materials)),
            ),
            temperature = 0.4,
        )
        return CoursePlanParser.parse(content).getOrElse { error ->
            throw ProviderRequestException(
                "模型返回的课程大纲不可用：${error.message}",
                error.cause?.message?.take(200),
            )
        }
    }
}
