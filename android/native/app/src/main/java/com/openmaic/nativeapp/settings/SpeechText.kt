package com.openmaic.nativeapp.settings

/** Converts model output into plain text that a system TTS engine can read. */
object SpeechText {
    fun clean(input: String): String = input
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), " ")
        .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("(?m)^#{1,6}\\s*"), "")
        .replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
        .replace(Regex("[*_~>#]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    /**
     * Splits long text into chunks at natural sentence boundaries. Each chunk is
     * kept below [maxChars] so a single cloud synthesis request stays quick.
     */
    fun chunks(input: String, maxChars: Int = 700): List<String> {
        require(maxChars >= 2) { "maxChars must be at least 2" }
        val text = input.trim()
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + maxChars, text.length)
            if (end < text.length) {
                val window = text.substring(start, end)
                val sentenceBreak = window.indexOfLast { it in "。！？!?；;.\n" }
                if (sentenceBreak >= window.length / 2) {
                    end = start + sentenceBreak + 1
                } else {
                    val spaceBreak = window.lastIndexOf(' ')
                    if (spaceBreak >= window.length / 2) end = start + spaceBreak
                }
            }
            if (end < text.length && end > start && Character.isHighSurrogate(text[end - 1])) {
                end -= 1
            }
            if (end <= start) end = minOf(start + maxChars, text.length)
            val piece = text.substring(start, end).trim()
            if (piece.isNotEmpty()) result.add(piece)
            start = end
        }
        return result
    }
}
