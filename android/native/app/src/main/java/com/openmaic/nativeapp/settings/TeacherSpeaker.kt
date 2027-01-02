package com.openmaic.nativeapp.settings

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import kotlin.math.max

data class TeacherVoiceOption(
    val name: String,
    val label: String,
    val localeLabel: String,
    val networkRequired: Boolean,
)

/**
 * Small wrapper around the system TTS engine. Speech synthesis happens on the
 * phone; the app never uploads audio or text for voice generation.
 */
class TeacherSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var pending: SpeechRequest? = null

    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var voices by mutableStateOf<List<TeacherVoiceOption>>(emptyList())
        private set

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    runCatching {
                        engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
                    }
                    voices = engine.voices.orEmpty()
                        .filter { isChinese(it) }
                        .sortedWith(
                            compareBy<Voice> { it.isNetworkConnectionRequired }
                                .thenBy { it.locale.toLanguageTag() }
                                .thenBy { it.name },
                        )
                        .map { voice ->
                            TeacherVoiceOption(
                                name = voice.name,
                                label = voice.locale.getDisplayName(Locale.SIMPLIFIED_CHINESE),
                                localeLabel = voice.locale.toLanguageTag(),
                                networkRequired = voice.isNetworkConnectionRequired,
                            )
                        }
                    ready = true
                    pending?.let { request ->
                        pending = null
                        speakNow(request)
                    }
                }
            } else {
                failed = true
                pending = null
            }
        }
    }

    fun speak(
        text: String,
        voiceName: String,
        rate: Float,
        pitch: Float,
    ): Boolean {
        val request = SpeechRequest(
            text = SpeechText.clean(text),
            voiceName = voiceName,
            rate = rate,
            pitch = pitch,
        )
        if (request.text.isBlank()) return true
        if (failed) return false
        if (!ready) {
            pending = request
            return true
        }
        return speakNow(request)
    }

    fun stop() {
        pending = null
        tts?.stop()
    }

    fun release() {
        pending = null
        ready = false
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun speakNow(request: SpeechRequest): Boolean {
        val engine = tts ?: return false
        runCatching {
            engine.setSpeechRate(request.rate.coerceIn(0.5f, 2.0f))
            engine.setPitch(request.pitch.coerceIn(0.5f, 2.0f))
            val voice = request.voiceName
                .takeIf { it.isNotBlank() }
                ?.let { name -> engine.voices?.firstOrNull { it.name == name } }
            when {
                voice != null -> engine.setVoice(voice)
                else -> engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
            }
            engine.stop()
            val limit = max(500, minOf(3500, TextToSpeech.getMaxSpeechInputLength()))
            val chunks = request.text.chunked(limit)
            chunks.forEachIndexed { index, chunk ->
                val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                engine.speak(
                    chunk,
                    mode,
                    null,
                    "openmaic-teacher-${System.nanoTime()}-$index",
                )
            }
        }.onFailure {
            return false
        }
        return true
    }

    private fun isChinese(voice: Voice): Boolean {
        val language = voice.locale.language.lowercase()
        return language.startsWith("zh") || language == "cmn" || language == "yue" || language == "zho"
    }

    private data class SpeechRequest(
        val text: String,
        val voiceName: String,
        val rate: Float,
        val pitch: Float,
    )
}
