package com.openmaic.nativeapp.settings

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class VoiceServiceException(
    message: String,
    val detail: String? = null,
    val code: Int? = null,
) : Exception(message)

data class ClonedVoice(
    val id: String,
    val title: String,
    val state: String,
)

/**
 * Small Fish Audio client for cloning a user-owned recording and synthesising
 * speech with the resulting voice.
 *
 * The API key is only ever sent in the Authorization header. This class does not
 * log requests or store credentials.
 */
class FishAudioClient(
    baseUrl: String = DEFAULT_BASE_URL,
    private val client: OkHttpClient = defaultClient(),
) {
    private val base = baseUrl.trim().trimEnd('/')

    suspend fun cloneVoice(
        apiKey: String,
        title: String,
        audioFile: File,
        mimeType: String,
    ): ClonedVoice {
        val key = requireKey(apiKey)
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isEmpty()) throw VoiceServiceException("请先填写音色名称")
        if (!audioFile.isFile) throw VoiceServiceException("没有找到参考录音文件")
        if (audioFile.length() > MAX_SAMPLE_BYTES) {
            throw VoiceServiceException("参考录音超过 20 MB，请剪短或压缩后再试")
        }
        val mediaType = mimeType.trim()
            .takeIf { it.isNotEmpty() }
            ?.toMediaTypeOrNull()
            ?: "application/octet-stream".toMediaType()
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("type", "tts")
            .addFormDataPart("title", cleanTitle)
            .addFormDataPart("description", "Cloned in OpenMAIC")
            .addFormDataPart("visibility", "private")
            .addFormDataPart("train_mode", "fast")
            .addFormDataPart("voices", audioFile.name, audioFile.asRequestBody(mediaType))
            .build()
        val createRequest = Request.Builder()
            .url("$base/model")
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .post(multipart)
            .build()
        var current = executeJson(createRequest) { parseModel(it) }
        if (current.id.isNullOrBlank()) {
            throw VoiceServiceException("Fish Audio 没有返回音色 ID，请重试")
        }

        // Fast clones normally come back trained. Wait a little for the others
        // so the first preview does not fail while the model is still warming up.
        val deadline = System.nanoTime() + CLONE_WAIT_MS * 1_000_000
        while (!current.isReady() && !current.hasFailed() && System.nanoTime() < deadline) {
            delay(POLL_INTERVAL_MS)
            val id = current.id ?: break
            val getRequest = Request.Builder()
                .url("$base/model/$id")
                .header("Authorization", "Bearer $key")
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val refreshed = executeJson(getRequest) { parseModel(it) }
            current = if (refreshed.id.isNullOrBlank()) refreshed.copy(id = id) else refreshed
        }
        if (current.hasFailed()) {
            throw VoiceServiceException("Fish Audio 音色克隆失败，请换一段更清晰的录音重试")
        }
        return ClonedVoice(
            id = current.id!!,
            title = cleanTitle,
            state = current.state?.takeIf { it.isNotBlank() }
                ?: if (current.isReady()) "trained" else "created",
        )
    }

    suspend fun listVoices(
        apiKey: String,
        pageSize: Int = 100,
        pageNumber: Int = 1,
    ): List<ClonedVoice> {
        val key = requireKey(apiKey)
        val size = pageSize.coerceIn(1, 100)
        val page = pageNumber.coerceAtLeast(1)
        val request = Request.Builder()
            .url("$base/model?self=true&page_size=$size&page_number=$page")
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return executeJson(request) { body ->
            json.decodeFromString<FishModelListDto>(body).items.mapNotNull { dto ->
                val id = dto.underscoreId ?: dto.id
                if (id.isNullOrBlank()) {
                    null
                } else {
                    ClonedVoice(
                        id = id,
                        title = dto.title?.trim().orEmpty(),
                        state = dto.state?.trim().orEmpty(),
                    )
                }
            }
        }
    }

    suspend fun getVoice(apiKey: String, voiceId: String): ClonedVoice {
        val key = requireKey(apiKey)
        val id = resolveVoiceId(voiceId)
        val request = Request.Builder()
            .url("$base/model/$id")
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val model = executeJson(request) { parseModel(it) }
        return ClonedVoice(
            id = model.id?.takeIf { it.isNotBlank() } ?: id,
            title = model.title?.trim().orEmpty(),
            state = model.state?.trim().orEmpty(),
        )
    }

    suspend fun synthesize(
        apiKey: String,
        text: String,
        voiceId: String,
        model: String = MODEL_FREE,
    ): ByteArray {
        val key = requireKey(apiKey)
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return ByteArray(0)
        if (voiceId.isBlank()) throw VoiceServiceException("还没有可用的自定义音色")
        if (cleanText.toByteArray(Charsets.UTF_8).size > MAX_TTS_BYTES) {
            throw VoiceServiceException("这段文字太长，无法一次朗读")
        }
        val payload = json.encodeToString(
            TtsRequest(
                text = cleanText,
                referenceId = voiceId.trim(),
                format = "mp3",
            ),
        )
        val request = Request.Builder()
            .url("$base/v1/tts")
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .header("Accept", "audio/*")
            .header("model", normalizeModel(model))
            .header("User-Agent", USER_AGENT)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return awaitCall(request) { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                throw failure(response.code, bytes.toString(Charsets.UTF_8))
            }
            if (bytes.isEmpty()) throw VoiceServiceException("Fish Audio 没有返回音频")
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("json") || contentType.startsWith("text/") ||
                bytes.firstOrNull() == '{'.code.toByte()
            ) {
                throw failureFromBody(bytes.toString(Charsets.UTF_8))
            }
            bytes
        }
    }

    /**
     * Streams MP3 bytes as Fish Audio generates them, so playback can start
     * before the whole clip has been produced. The low-latency mode and a
     * smaller first chunk reduce time-to-first-audio; on s3-pro-free the
     * server accepts them and streams at balanced latency.
     */
    suspend fun streamSpeech(
        apiKey: String,
        text: String,
        voiceId: String,
        model: String = MODEL_FREE,
        onAudio: (ByteArray) -> Unit,
    ) {
        val key = requireKey(apiKey)
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        if (voiceId.isBlank()) throw VoiceServiceException("还没有可用的自定义音色")
        if (cleanText.toByteArray(Charsets.UTF_8).size > MAX_TTS_BYTES) {
            throw VoiceServiceException("这段文字太长，无法一次朗读")
        }
        val payload = json.encodeToString(
            StreamTtsRequest(
                text = cleanText,
                referenceId = voiceId.trim(),
                format = "mp3",
                chunkLength = STREAM_CHUNK_LENGTH,
                latency = STREAM_LATENCY,
            ),
        )
        val request = Request.Builder()
            .url("$base/v1/tts")
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .header("Accept", "audio/*")
            .header("model", normalizeModel(model))
            .header("User-Agent", USER_AGENT)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        awaitCall(request) { response ->
            if (!response.isSuccessful) {
                val errorBody = response.body?.bytes() ?: ByteArray(0)
                throw failure(response.code, errorBody.toString(Charsets.UTF_8))
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val body = response.body ?: throw VoiceServiceException("Fish Audio 没有返回音频")
            if (contentType.contains("json") || contentType.startsWith("text/")) {
                throw failureFromBody(body.bytes().toString(Charsets.UTF_8))
            }
            val input = body.byteStream()
            val buffer = ByteArray(16 * 1024)
            var received = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                if (received == 0) {
                    val preview = String(buffer, 0, minOf(count, 4096), Charsets.UTF_8)
                    if (preview.trimStart().startsWith("{")) {
                        throw failureFromBody(preview)
                    }
                }
                received += count
                onAudio(buffer.copyOf(count))
            }
            if (received == 0) throw VoiceServiceException("Fish Audio 没有返回音频")
        }
    }

    private suspend fun <T> executeJson(request: Request, parse: (String) -> T): T =
        awaitCall(request) { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw failure(response.code, body)
            if (body.isBlank()) throw VoiceServiceException("Fish Audio 没有返回内容")
            try {
                parse(body)
            } catch (e: SerializationException) {
                throw VoiceServiceException("Fish Audio 返回了无法解析的内容", e.message?.take(200))
            } catch (e: IllegalArgumentException) {
                throw VoiceServiceException("Fish Audio 返回了无法解析的内容", e.message?.take(200))
            }
        }

    /**
     * Runs an OkHttp call and cancels it when the coroutine is cancelled, so
     * stopping speech or leaving the screen does not leave a request (and its
     * billable TTS generation) running in the background.
     */
    private suspend fun <T> awaitCall(request: Request, read: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWith(Result.failure(networkFailure(e)))
                }

                override fun onResponse(call: Call, response: Response) {
                    if (!continuation.isActive) {
                        response.close()
                        return
                    }
                    val result = runCatching { response.use(read) }
                    if (result.isSuccess) {
                        continuation.resumeWith(Result.success(result.getOrThrow()))
                    } else {
                        val failure = result.exceptionOrNull()
                        val mapped: Throwable = when (failure) {
                            is VoiceServiceException -> failure
                            is IOException -> networkFailure(failure)
                            null -> VoiceServiceException("Fish Audio 请求失败，请稍后重试")
                            else -> failure
                        }
                        continuation.resumeWith(Result.failure(mapped))
                    }
                }
            })
        }

    private fun networkFailure(error: IOException): VoiceServiceException =
        VoiceServiceException("无法连接 Fish Audio，请检查网络后重试", error.message?.take(200))

    private fun parseModel(body: String): FishModel =
        json.decodeFromString<FishModelDto>(body).let { dto ->
            FishModel(
                id = dto.underscoreId ?: dto.id,
                title = dto.title,
                state = dto.state,
            )
        }

    private fun requireKey(apiKey: String): String {
        val key = apiKey.trim()
        if (key.isEmpty()) throw VoiceServiceException("请先填写 Fish Audio API Key")
        return key
    }

    private fun failure(code: Int, body: String): VoiceServiceException {
        val message = when (code) {
            400 -> "Fish Audio 请求参数不正确（400）"
            401 -> "Fish Audio API Key 无效（401）"
            402 -> "Fish Audio 额度不足或已达到消费限额（402）"
            403 -> "Fish Audio API Key 权限不足（403）"
            404 -> "没找到 Fish Audio 接口或音色（404）"
            413 -> "参考录音文件太大（413）"
            422 -> "Fish Audio 无法处理该请求（422）"
            429 -> "Fish Audio 请求过于频繁或免费额度受限（429）"
            in 500..599 -> "Fish Audio 暂时不可用（$code）"
            else -> "Fish Audio 请求失败（HTTP $code）"
        }
        return VoiceServiceException(message, errorDetail(body), code)
    }

    private fun failureFromBody(body: String): VoiceServiceException {
        val detail = errorDetail(body)
        return VoiceServiceException(
            "Fish Audio 返回了错误响应而不是音频" + detail?.let { "：$it" }.orEmpty(),
        )
    }

    private fun errorDetail(body: String): String? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        val parsed = runCatching {
            json.decodeFromString<FishErrorDto>(trimmed).message
        }.getOrNull()
        return (parsed ?: trimmed)
            .replace(Regex("\\s+"), " ")
            .take(300)
            .takeIf { it.isNotBlank() }
    }

    private fun normalizeModel(model: String): String =
        if (model.trim() == MODEL_STANDARD) MODEL_STANDARD else MODEL_FREE

    private data class FishModel(
        val id: String?,
        val title: String?,
        val state: String?,
    ) {
        fun isReady(): Boolean {
            val value = state?.lowercase().orEmpty()
            return value.isBlank() || value == "trained" || value == "ready" || value == "completed"
        }

        fun hasFailed(): Boolean {
            val value = state?.lowercase().orEmpty()
            return value.contains("fail") || value.contains("error")
        }
    }

    @Serializable
    private data class FishModelDto(
        @SerialName("_id") val underscoreId: String? = null,
        val id: String? = null,
        val title: String? = null,
        val state: String? = null,
    )

    @Serializable
    private data class FishModelListDto(
        val items: List<FishModelDto> = emptyList(),
    )

    @Serializable
    private data class FishErrorDto(val message: String? = null)

    @Serializable
    private data class TtsRequest(
        val text: String,
        @SerialName("reference_id") val referenceId: String,
        val format: String,
    )

    @Serializable
    private data class StreamTtsRequest(
        val text: String,
        @SerialName("reference_id") val referenceId: String,
        val format: String,
        @SerialName("chunk_length") val chunkLength: Int,
        val latency: String,
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://api.fish.audio"
        const val MODEL_FREE = "s3-pro-free"
        const val MODEL_STANDARD = "s3-pro"
        const val MAX_SAMPLE_BYTES = 20L * 1024 * 1024

        private const val USER_AGENT = "OpenMAIC-Native"
        private const val CLONE_WAIT_MS = 35_000L
        private const val POLL_INTERVAL_MS = 1_500L
        private const val MAX_TTS_BYTES = 250_000
        private const val STREAM_CHUNK_LENGTH = 100
        private const val STREAM_LATENCY = "low"
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(240, TimeUnit.SECONDS)
            .build()

        fun resolveVoiceId(raw: String): String {
            val trimmed = raw.trim()
            val fromLink = Regex(
                """https?://(?:www\.)?fish\.audio/(?:[a-z]{2}(?:-[A-Za-z]{2})?/)?(?:m|model|voice)/([A-Za-z0-9_-]+)""",
            ).find(trimmed)?.groupValues?.get(1)
            val id = fromLink ?: trimmed
            if (id.isEmpty()) throw VoiceServiceException("请先填写已有音色 ID")
            if (!id.matches(Regex("[A-Za-z0-9_-]{1,160}"))) {
                throw VoiceServiceException("音色 ID 格式不正确，请填写 Fish Audio 音色 ID")
            }
            return id
        }
    }
}
