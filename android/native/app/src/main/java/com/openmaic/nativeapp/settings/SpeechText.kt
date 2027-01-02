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
}
