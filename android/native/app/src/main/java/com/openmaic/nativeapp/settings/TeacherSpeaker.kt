package com.openmaic.nativeapp.settings

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

data class TeacherVoiceOption(
    val name: String,
    val label: String,
    val localeLabel: String,
    val networkRequired: Boolean,
)

/**
 * Reads the teacher's reply with either the system TTS engine or the user's
 * cloned Fish Audio voice. Custom-voice synthesis is lazy: the key is read from
 * encrypted storage only when speech is requested.
 */
class TeacherSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private val voiceKeyStore = CustomVoiceKeyStore(appContext)
    private val externalKeyStore = ExternalTtsKeyStore(appContext)
    private val fishClient = FishAudioClient()
    private val externalTtsClient = ExternalTtsClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tts: TextToSpeech? = null
    private var pending: SpeechRequest? = null
    private var remoteJob: Job? = null
    @Volatile private var player: MediaPlayer? = null
    @Volatile private var streamSource: BufferedMediaDataSource? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var generation = 0L

    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var voices by mutableStateOf<List<TeacherVoiceOption>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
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
                if (pending != null) {
                    pending = null
                    error = "当前设备没有可用的文字转语音引擎，请检查系统设置"
                }
            }
        }
    }

    /**
     * Queue [text] for speech. The key overrides let the settings screen
     * preview a key that has not been saved yet. Errors are reported through
     * [error].
     */
    fun speak(
        text: String,
        teacher: TeacherProfile,
        fishKeyOverride: String? = null,
        externalKeyOverride: String? = null,
    ): Boolean {
        error = null
        if (teacher.usesExternalVoice) {
            return speakExternal(text, teacher, externalKeyOverride)
        }
        if (teacher.usesCustomVoice) {
            return speakCustom(text, teacher, fishKeyOverride)
        }
        stopRemoteSpeech()
        return speakSystem(text, teacher)
    }

    private fun speakSystem(text: String, teacher: TeacherProfile): Boolean {
        val request = SpeechRequest(
            text = SpeechText.clean(text),
            voiceName = teacher.voiceName,
            rate = teacher.voiceRate,
            pitch = teacher.voicePitch,
        )
        if (request.text.isBlank()) return true
        if (failed) {
            error = "系统语音不可用，请检查文字转语音设置"
            return false
        }
        if (!ready) {
            pending = request
            return true
        }
        return speakNow(request)
    }

    private fun speakCustom(
        text: String,
        teacher: TeacherProfile,
        fishKeyOverride: String?,
    ): Boolean {
        val cleaned = SpeechText.clean(text)
        if (cleaned.isBlank()) return true
        val voiceId = teacher.customVoiceId.trim()
        if (voiceId.isBlank()) {
            error = "还没有可用的自定义音色，请先在设置里克隆并保存"
            return false
        }
        pending = null
        runCatching { tts?.stop() }
        stopRemoteSpeech()
        val speechChunks = SpeechText.chunks(cleaned)
        if (speechChunks.isEmpty()) return true
        val myGeneration = generation
        val rate = teacher.voiceRate.coerceIn(0.5f, 2.0f)
        val pitch = teacher.voicePitch.coerceIn(0.5f, 2.0f)
        val model = teacher.customVoiceModel
        busy = true
        remoteJob = scope.launch {
            try {
                val key = fishKeyOverride?.trim()?.takeIf { it.isNotEmpty() }
                    ?: try {
                        voiceKeyStore.readApiKey()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (myGeneration == generation) {
                            error = "读取保存的 Fish Audio API Key 失败，请在设置里重新填写"
                        }
                        return@launch
                    }
                if (key.isNullOrBlank()) {
                    if (myGeneration == generation) {
                        error = "请先填写并保存 Fish Audio API Key"
                    }
                    return@launch
                }
                for (chunk in speechChunks) {
                    playStreamingChunk(key, chunk, voiceId, model, rate, pitch)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportSpeechError(myGeneration, e, "自定义音色朗读失败")
            } finally {
                if (myGeneration == generation) {
                    busy = false
                    remoteJob = null
                }
            }
        }
        return true
    }

    private suspend fun playStreamingChunk(
        key: String,
        text: String,
        voiceId: String,
        model: String,
        speed: Float,
        pitch: Float,
    ) = coroutineScope {
        val buffer = GrowingAudioBuffer()
        val fetchJob = launch(Dispatchers.IO) {
            try {
                fishClient.streamSpeech(key, text, voiceId, model) { bytes ->
                    buffer.append(bytes)
                }
                buffer.finish()
            } catch (e: CancellationException) {
                buffer.cancel()
                throw e
            } catch (e: Exception) {
                buffer.fail(e)
                throw e
            }
        }
        try {
            playStreamingAudio(buffer, speed, pitch)
        } catch (e: CancellationException) {
            throw e
        } catch (playbackError: Exception) {
            if (playbackError is VoiceServiceException) throw playbackError
            val streamFailure = buffer.failureOrNull()
            if (streamFailure is VoiceServiceException) throw streamFailure
            // MediaPlayer rejected the streaming source (some vendor players
            // need a seekable file). Fall back to the buffered path so speech
            // still works, at the cost of waiting for the whole clip again.
            fetchJob.cancel()
            buffer.cancel()
            val audio = fishClient.synthesize(key, text, voiceId, model)
            val file = writeTempAudio(audio, ExternalTtsFormats.MP3)
            try {
                playAudio(file, speed, pitch)
            } finally {
                file.delete()
            }
        } finally {
            fetchJob.cancel()
        }
    }

    private fun speakExternal(
        text: String,
        teacher: TeacherProfile,
        apiKeyOverride: String?,
    ): Boolean {
        val cleaned = SpeechText.clean(text)
        if (cleaned.isBlank()) return true
        val endpointError = ExternalTtsEndpoint.validationError(teacher.externalTtsBaseUrl)
        if (endpointError != null) {
            error = endpointError
            return false
        }
        pending = null
        runCatching { tts?.stop() }
        stopRemoteSpeech()
        val speechChunks = SpeechText.chunks(cleaned)
        if (speechChunks.isEmpty()) return true
        val myGeneration = generation
        val rate = teacher.voiceRate.coerceIn(0.5f, 2.0f)
        val pitch = teacher.voicePitch.coerceIn(0.5f, 2.0f)
        val extension = ExternalTtsFormats.normalize(teacher.externalTtsFormat)
        busy = true
        remoteJob = scope.launch {
            try {
                val key = apiKeyOverride?.trim()?.takeIf { it.isNotEmpty() }
                    ?: try {
                        externalKeyStore.readApiKey()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (myGeneration == generation) {
                            error = "读取保存的通用 TTS API Key 失败，请在设置里重新填写"
                        }
                        return@launch
                    }
                for (chunk in speechChunks) {
                    val audio = externalTtsClient.synthesize(
                        baseUrl = teacher.externalTtsBaseUrl,
                        apiKey = key,
                        text = chunk,
                        model = teacher.externalTtsModel,
                        voice = teacher.externalTtsVoice,
                        format = extension,
                    )
                    val file = writeTempAudio(audio, extension)
                    try {
                        playAudio(file, rate, pitch)
                    } finally {
                        file.delete()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportSpeechError(myGeneration, e, "通用 TTS 朗读失败")
            } finally {
                if (myGeneration == generation) {
                    busy = false
                    remoteJob = null
                }
            }
        }
        return true
    }

    private fun reportSpeechError(
        expectedGeneration: Long,
        failure: Exception,
        fallback: String,
    ) {
        if (expectedGeneration != generation) return
        val detail = (failure as? VoiceServiceException)?.detail
        error = if (detail.isNullOrBlank()) {
            failure.message ?: fallback
        } else {
            "${failure.message ?: fallback}：$detail"
        }
    }

    private suspend fun writeTempAudio(
        bytes: ByteArray,
        extension: String,
    ): File = withContext(Dispatchers.IO) {
        val directory = File(appContext.cacheDir, "teacher-speech").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - CACHE_MAX_AGE_MS
        directory.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) runCatching { file.delete() }
        }
        val file = File(
            directory,
            "tts_${System.currentTimeMillis()}_${(System.nanoTime() and 0xFFFF)}.$extension",
        )
        file.writeBytes(bytes)
        file
    }

    private suspend fun playAudio(file: File, speed: Float, pitch: Float) =
        playMedia(speed, pitch, stream = null, file = file)

    private suspend fun playStreamingAudio(
        buffer: GrowingAudioBuffer,
        speed: Float,
        pitch: Float,
    ) = playMedia(
        speed,
        pitch,
        stream = BufferedMediaDataSource(buffer),
        file = null,
    )

    private suspend fun playMedia(
        speed: Float,
        pitch: Float,
        stream: BufferedMediaDataSource?,
        file: File?,
    ) =
        suspendCancellableCoroutine<Unit> { continuation ->
            val player = MediaPlayer()
            val finished = AtomicBoolean(false)

            fun cleanUp() {
                if (!finished.compareAndSet(false, true)) return
                runCatching { stream?.close() }
                if (streamSource === stream) streamSource = null
                runCatching { player.reset() }
                runCatching { player.release() }
                if (this@TeacherSpeaker.player === player) this@TeacherSpeaker.player = null
            }

            fun finish() {
                if (!finished.compareAndSet(false, true)) return
                runCatching { stream?.close() }
                if (streamSource === stream) streamSource = null
                runCatching { player.reset() }
                runCatching { player.release() }
                if (this@TeacherSpeaker.player === player) this@TeacherSpeaker.player = null
                continuation.resumeWith(Result.success(Unit))
            }

            fun fail(error: Exception) {
                if (!finished.compareAndSet(false, true)) return
                runCatching { stream?.close() }
                if (streamSource === stream) streamSource = null
                runCatching { player.reset() }
                runCatching { player.release() }
                if (this@TeacherSpeaker.player === player) this@TeacherSpeaker.player = null
                continuation.resumeWith(Result.failure(error))
            }

            this@TeacherSpeaker.player = player
            if (stream != null) this@TeacherSpeaker.streamSource = stream
            try {
                if (stream != null) {
                    player.setDataSource(stream)
                } else {
                    player.setDataSource(file?.absolutePath ?: throw IOException("没有找到语音文件"))
                }
                player.setOnPreparedListener { prepared ->
                    if (!continuation.isActive) {
                        cleanUp()
                        return@setOnPreparedListener
                    }
                    runCatching {
                        prepared.playbackParams = prepared.playbackParams
                            .setSpeed(speed)
                            .setPitch(pitch)
                        prepared.start()
                    }.onFailure { failure ->
                        fail(failure as? Exception ?: Exception(failure))
                    }
                }
                player.setOnCompletionListener { finish() }
                player.setOnErrorListener { _, _, _ ->
                    val streamFailure = stream?.failureOrNull()
                    fail(
                        when (streamFailure) {
                            is VoiceServiceException -> streamFailure
                            is IOException -> streamFailure
                            null -> IOException("语音播放失败")
                            else -> IOException(streamFailure.message ?: "语音播放失败", streamFailure)
                        },
                    )
                    true
                }
                continuation.invokeOnCancellation {
                    mainHandler.post { cleanUp() }
                }
                player.prepareAsync()
            } catch (e: Exception) {
                fail(e)
            }
        }

    fun stop() {
        pending = null
        runCatching { tts?.stop() }
        stopRemoteSpeech()
    }

    fun clearError() {
        error = null
    }

    private fun stopRemoteSpeech() {
        generation++
        remoteJob?.cancel()
        remoteJob = null
        runCatching { streamSource?.close() }
        streamSource = null
        player?.let { active ->
            runCatching { active.stop() }
            runCatching { active.reset() }
            runCatching { active.release() }
        }
        player = null
        busy = false
    }

    fun release() {
        pending = null
        ready = false
        stopRemoteSpeech()
        scope.cancel()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun speakNow(request: SpeechRequest): Boolean {
        val engine = tts
        if (engine == null) {
            error = "系统语音不可用，请检查文字转语音设置"
            return false
        }
        val result = runCatching {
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
        }
        if (result.isFailure) {
            error = "系统语音不可用，请检查文字转语音设置"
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

    private companion object {
        const val CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1000
    }
}
