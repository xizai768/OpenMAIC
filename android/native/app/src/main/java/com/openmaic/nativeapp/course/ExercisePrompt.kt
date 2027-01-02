package com.openmaic.nativeapp.course

import com.openmaic.nativeapp.data.ChapterEntity
import com.openmaic.nativeapp.data.CourseEntity

object ExercisePrompt {
    val SYSTEM = """
        你是出题助手。根据课程章节信息，生成 3 道练习题，只输出一个 JSON 对象，不要输出 Markdown 代码块、解释或任何多余文字。
        JSON 结构：
        {"exercises":[{"type":"choice","question":"题干","options":["选项A","选项B","选项C","选项D"],"answerIndex":1,"explanation":"为什么"},{"type":"short","question":"题干","referenceAnswer":"参考答案","explanation":"为什么"}]}
        要求：
        - 至少 2 道 choice，1 道 short；
        - choice 的 options 是 4 个选项字符串，answerIndex 是正确选项的下标（从 0 开始）；
        - short 是简答题，referenceAnswer 是参考答案；
        - explanation 说明答案为什么正确；
        - 使用简体中文，紧扣本章学习目标；
        - 如果提供了学习材料，题目应优先考查材料中的内容，不要编造材料外的事实。
    """.trimIndent()

    fun user(
        course: CourseEntity,
        chapter: ChapterEntity,
        chapterIndex: Int,
        materials: List<MaterialContent> = emptyList(),
    ): String = buildString {
        appendLine("课程：${course.title}")
        appendLine("章节：第 ${chapterIndex + 1} 章 ${chapter.title}")
        if (course.goal.isNotBlank()) appendLine("学习者目标：${course.goal}")
        appendLine("难度：${course.level}")
        if (chapter.objectives.isNotEmpty()) {
            appendLine("本章学习目标：")
            chapter.objectives.forEach { appendLine("- $it") }
        }
        val materialBlock = MaterialPrompt.format(
            materials = materials,
            focus = buildString {
                append(chapter.title)
                chapter.objectives.forEach { append(' ').append(it) }
            },
            maxChars = 3000,
        )
        if (materialBlock.isNotBlank()) {
            appendLine()
            append(materialBlock)
            appendLine()
        }
    }.trim()

    fun gradeSystem(): String = """
        你是一位严谨的教师。根据题目、参考答案和学习者的回答，判断学习者是否答对，并给出简短反馈。
        只输出一个 JSON 对象，不要输出其它文字：{"correct":true,"feedback":"..."}
        要求：
        - 核心意思正确即可判对，不要求与参考答案逐字一致；
        - feedback 用简体中文，指出对在哪里、缺少什么；判错时给出关键提示，但不要代替学习者完整作答。
    """.trimIndent()

    fun gradeUser(question: String, referenceAnswer: String, learnerAnswer: String): String = buildString {
        appendLine("题目：${question.trim()}")
        appendLine("参考答案：${referenceAnswer.trim()}")
        appendLine("学习者回答：${learnerAnswer.trim()}")
    }.trim()
}
