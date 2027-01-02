package com.openmaic.nativeapp.course

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

data class ExerciseItem(
    val type: String,
    val question: String,
    val options: List<String>,
    val answerIndex: Int,
    val referenceAnswer: String,
    val explanation: String,
) {
    companion object {
        const val TYPE_CHOICE = "choice"
        const val TYPE_SHORT = "short"
    }
}

data class GradeResult(
    val correct: Boolean,
    val feedback: String,
)

object ExercisePlanParser {
    private const val MAX_EXERCISES = 8
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(raw: String): Result<List<ExerciseItem>> {
        val payload = extractJsonObject(raw)
            ?: return Result.failure(IllegalArgumentException("模型没有返回练习题（找不到 JSON）"))
        val plan = runCatching { json.decodeFromString<RawExercisePlan>(payload) }
            .getOrElse { error ->
                return Result.failure(IllegalArgumentException("模型返回的练习题无法解析", error))
            }
        val rawItems = plan.exercises.orEmpty()
        if (rawItems.isEmpty()) {
            return Result.failure(IllegalArgumentException("模型没有生成任何题目"))
        }
        if (rawItems.size > MAX_EXERCISES) {
            return Result.failure(IllegalArgumentException("题目数量过多（最多 $MAX_EXERCISES 道）"))
        }
        val result = rawItems.mapIndexed { index, item ->
            val question = item.question?.trim().orEmpty()
            if (question.isEmpty()) {
                return Result.failure(IllegalArgumentException("第 ${index + 1} 题缺少题干"))
            }
            val explanation = item.explanation?.trim().orEmpty()
            when (item.type?.trim()?.lowercase()) {
                ExerciseItem.TYPE_CHOICE -> {
                    val options = item.options.orEmpty().map { it.trim() }
                    if (options.size !in 2..6 || options.any { it.isEmpty() }) {
                        return Result.failure(IllegalArgumentException("第 ${index + 1} 题选项数量不正确"))
                    }
                    val answerIndex = item.answerIndex
                    if (answerIndex == null || answerIndex !in options.indices) {
                        return Result.failure(IllegalArgumentException("第 ${index + 1} 题答案下标不正确"))
                    }
                    ExerciseItem(
                        type = ExerciseItem.TYPE_CHOICE,
                        question = question,
                        options = options,
                        answerIndex = answerIndex,
                        referenceAnswer = options[answerIndex],
                        explanation = explanation,
                    )
                }

                ExerciseItem.TYPE_SHORT -> {
                    val reference = item.referenceAnswer?.trim().orEmpty()
                    if (reference.isEmpty()) {
                        return Result.failure(IllegalArgumentException("第 ${index + 1} 题缺少参考答案"))
                    }
                    ExerciseItem(
                        type = ExerciseItem.TYPE_SHORT,
                        question = question,
                        options = emptyList(),
                        answerIndex = -1,
                        referenceAnswer = reference,
                        explanation = explanation,
                    )
                }

                else -> return Result.failure(IllegalArgumentException("第 ${index + 1} 题类型无法识别"))
            }
        }
        return Result.success(result)
    }
}

object GradeParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(raw: String): Result<GradeResult> {
        val payload = extractJsonObject(raw)
            ?: return Result.failure(IllegalArgumentException("模型没有返回批改结果（找不到 JSON）"))
        val parsed = runCatching { json.decodeFromString<RawGrade>(payload) }
            .getOrElse { error ->
                return Result.failure(IllegalArgumentException("模型返回的批改结果无法解析", error))
            }
        val correct = parsed.correct
            ?: return Result.failure(IllegalArgumentException("批改结果缺少 correct 字段"))
        return Result.success(
            GradeResult(correct = correct, feedback = parsed.feedback?.trim().orEmpty()),
        )
    }
}

@Serializable
private data class RawExercisePlan(val exercises: List<RawExercise>? = null)

@Serializable
private data class RawExercise(
    val type: String? = null,
    val question: String? = null,
    val options: List<String>? = null,
    val answerIndex: Int? = null,
    val referenceAnswer: String? = null,
    val explanation: String? = null,
)

@Serializable
private data class RawGrade(val correct: Boolean? = null, val feedback: String? = null)
