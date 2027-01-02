package com.openmaic.nativeapp.course

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

data class CoursePlan(
    val title: String,
    val chapters: List<ChapterPlan>,
)

data class ChapterPlan(
    val title: String,
    val objectives: List<String>,
)

/**
 * Parses and validates the course plan JSON returned by the model. Validation
 * lives at the schema boundary so downstream layers receive a well-formed plan.
 */
object CoursePlanParser {
    private const val MAX_TITLE_LENGTH = 120
    private const val MAX_CHAPTERS = 12
    private const val MAX_OBJECTIVES = 6

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(raw: String): Result<CoursePlan> {
        val payload = extractJsonObject(raw)
            ?: return Result.failure(IllegalArgumentException("模型没有返回课程大纲（找不到 JSON）"))
        val parsed = runCatching { json.decodeFromString<RawPlan>(payload) }
            .getOrElse { error ->
                return Result.failure(IllegalArgumentException("模型返回的课程大纲无法解析", error))
            }
        val title = parsed.title?.trim().orEmpty()
        if (title.isEmpty()) return Result.failure(IllegalArgumentException("课程缺少标题"))
        if (title.length > MAX_TITLE_LENGTH) {
            return Result.failure(IllegalArgumentException("课程标题过长"))
        }
        val chapters = parsed.chapters.orEmpty()
        if (chapters.isEmpty()) {
            return Result.failure(IllegalArgumentException("课程大纲至少需要一个章节"))
        }
        if (chapters.size > MAX_CHAPTERS) {
            return Result.failure(IllegalArgumentException("课程章节过多（最多 $MAX_CHAPTERS 个）"))
        }
        val cleaned = chapters.mapIndexed { index, chapter ->
            val chapterTitle = chapter.title?.trim().orEmpty()
            if (chapterTitle.isEmpty()) {
                return Result.failure(IllegalArgumentException("第 ${index + 1} 章缺少标题"))
            }
            if (chapterTitle.length > MAX_TITLE_LENGTH) {
                return Result.failure(IllegalArgumentException("第 ${index + 1} 章标题过长"))
            }
            val objectives = chapter.objectives.orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(MAX_OBJECTIVES)
            ChapterPlan(chapterTitle, objectives)
        }
        return Result.success(CoursePlan(title, cleaned))
    }

    private fun extractJsonObject(raw: String): String? {
        var text = raw.trim()
        if (text.startsWith("```")) {
            val firstNewline = text.indexOf('\n')
            text = if (firstNewline >= 0) text.substring(firstNewline + 1) else text.removePrefix("```")
            val fenceEnd = text.lastIndexOf("```")
            if (fenceEnd >= 0) text = text.substring(0, fenceEnd).trim()
        }
        if (text.startsWith("{") && text.endsWith("}")) return text
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }
}

@Serializable
private data class RawPlan(
    val title: String? = null,
    val chapters: List<RawChapter>? = null,
)

@Serializable
private data class RawChapter(
    val title: String? = null,
    val objectives: List<String>? = null,
)
