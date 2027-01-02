package com.openmaic.nativeapp.course

object CoursePrompt {
    val SYSTEM = """
        你是课程设计助手。根据学习者给出的主题、目标和难度，设计一份可在应用内学习的中文课程大纲。
        只输出一个 JSON 对象，不要输出 Markdown 代码块、解释或任何多余文字。JSON 结构必须是：
        {"title":"课程标题","chapters":[{"title":"章节标题","objectives":["学习目标1","学习目标2"]}]}
        要求：
        - chapters 为 3 到 6 个，按学习顺序排列；
        - 每个章节有 1 到 3 条 objectives，每条一句话；
        - 标题和目标使用简体中文（专有名词除外）；
        - 所有内容直接回应学习者的主题与目标；
        - 如果提供了学习材料，课程应围绕材料组织，并与学习者主题相符，不要偏离材料。
    """.trimIndent()

    fun user(
        topic: String,
        goal: String,
        level: String,
        materials: List<MaterialContent> = emptyList(),
    ): String = buildString {
        appendLine("学习主题：")
        appendLine(topic.trim().ifEmpty { "未指定，请根据学习材料提炼课程主题" })
        appendLine()
        appendLine("学习目标：")
        appendLine(goal.trim().ifEmpty { "未指定，请根据主题给出合理的入门到进阶目标" })
        appendLine()
        appendLine("难度：")
        appendLine(level.trim().ifEmpty { "基础" })
        val materialBlock = MaterialPrompt.format(
            materials = materials,
            focus = listOf(topic, goal).joinToString(" "),
            maxChars = MaterialPrompt.DEFAULT_MAX_CHARS,
        )
        if (materialBlock.isNotBlank()) {
            appendLine()
            append(materialBlock)
            appendLine()
        }
    }.trim()
}
