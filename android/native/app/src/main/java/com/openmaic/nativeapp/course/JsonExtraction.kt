package com.openmaic.nativeapp.course

/** Extracts the outermost JSON object from a model reply, tolerating prose or fences. */
internal fun extractJsonObject(raw: String): String? {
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
