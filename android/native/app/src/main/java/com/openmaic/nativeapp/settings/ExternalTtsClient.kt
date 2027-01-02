package com.openmaic.nativeapp.settings

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Resolves the endpoint for a generic TTS service. The configured base URL may
 * be either the service root (for example `https://host/v1`) or the complete
 * `/audio/speech` endpoint. Query strings are deliberately rejected because
 * appending the path to a URL with a query would silently change its meaning.
 */
object ExternalTtsEndpoint {
    fun resolve(baseUrl: String): HttpUrl? {
        val raw = baseUrl.trim()
        if (raw.isEmpty()) return null
        val base = raw.toHttpUrlOrNull() ?: return null
        if (base.query != null || base.fragment != null) return null
        val path = base.encodedPath.trimEnd('/')
        val targetPath = if (path.endsWith("/audio/speech")) path else "$path/audio/speech"
        return base.newBuilder().encodedPath(targetPath).build()
    }

    fun validationError(baseUrl: String): String? = when {
        baseUrl.isBlank() -> "请先填写通用 TTS 服务地址"
        resolve(baseUrl) == null ->
            "通用 TTS 服务地址无效，需要以 http:// 或 https:// 开头，且不要带查询参数"
        else -> null
    }
}

data class ExternalTtsFormat(
    val id: String,
    val label: String,
    val description: String,
)

object ExternalTtsFormats {
    const val MP3 = "mp3"
    const val WAV = "wav"

    val all = listOf(
        ExternalTtsFormat(MP3, "MP3", "兼容性最好，文件较小"),
        ExternalTtsFormat(WAV, "WAV", "无损，适合多数本地 TTS 服务"),
    )

    fun normalize(value: String): String =
        all.firstOrNull { it.id == value.trim().lowercase() }?.id ?: MP3
}

/**
 * Minimal client for OpenAI-compatible speech synthesis:
 *
 * `POST {baseUrl}/audio/speech` with JSON `{model, input, voice, response_format}`.
 *
 * The API key is optional for local services and is only ever sent in the
 * Authorization header. Nothing is logged or persisted here. Cancelling the
 * coroutine cancels the HTTP call, so stopping speech does not leave a remote
 * synthesis running.
 */
class ExternalTtsClient(
    private val client: OkHttpClient = defaultClient(),
) {
    suspend fun synthesize(
        baseUrl: String,
        apiKey: String?,
        text: String,
        model: String = "",
        voice: String = "",
        format: String = ExternalTtsFormats.MP3,
    ): ByteArray {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return ByteArray(0)
        val endpoint = ExternalTtsEndpoint.resolve(baseUrl)
            ?: throw VoiceServiceException(
                ExternalTtsEndpoint.validationError(baseUrl)
                    ?: "通用 TTS 服务地址无效",
            )
        if (cleanText.toByteArray(Charsets.UTF_8).size > MAX_TTS_BYTES) {
            throw VoiceServiceException("这段文字太长，无法一次朗读")
        }
        val cleanFormat = ExternalTtsFormats.normalize(format)
        val payload = buildJsonObject {
            if (model.isNotBlank()) put("model", model.trim())
            put("input", cleanText)
            if (voice.isNotBlank()) put("voice", voice.trim())
            put("response_format", cleanFormat)
        }
        val requestBuilder = Request.Builder()
            .url(endpoint)
            .header("Content-Type", "application/json")
            .header("Accept", "audio/*")
            .header("User-Agent", USER_AGENT)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        apiKey?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            requestBuilder.header("Authorization", "Bearer $key")
        }
        return awaitCall(requestBuilder.build()) { response ->
            val body = response.body
            if (!response.isSuccessful) {
                val errorText = body?.let { readTextLimited(it) }.orEmpty()
                throw failure(response.code, errorText)
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("json") ||
                contentType.startsWith("text/") ||
                contentType.contains("html")
            ) {
                val errorText = body?.let { readTextLimited(it) }.orEmpty()
                throw failureFromBody(errorText)
            }
            val bytes = body?.let { readAudioBytes(it) } ?: ByteArray(0)
            if (bytes.isEmpty()) throw VoiceServiceException("通用 TTS 服务没有返回音频")
            if (bytes.firstOrNull() == '{'.code.toByte()) {
                throw failureFromBody(bytes.toString(Charsets.UTF_8))
            }
            bytes
        }
    }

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
                            null -> VoiceServiceException("通用 TTS 请求失败，请稍后重试")
                            else -> failure
                        }
                        continuation.resumeWith(Result.failure(mapped))
                    }
                }
            })
        }

    private fun networkFailure(error: IOException): VoiceServiceException {
        val message = when (error) {
            is SocketTimeoutException ->
                "通用 TTS 服务响应超时，请检查服务状态后重试"
            is UnknownHostException ->
                "无法解析通用 TTS 服务地址，请检查地址和网络"
            else -> "无法连接通用 TTS 服务，请检查地址和网络"
        }
        return VoiceServiceException(message, error.message?.take(200))
    }

    private fun readAudioBytes(body: ResponseBody): ByteArray {
        val declared = body.contentLength()
        if (declared > MAX_AUDIO_BYTES.toLong()) {
            throw VoiceServiceException("通用 TTS 返回的音频过大，无法播放")
        }
        return body.byteStream().use { input ->
            val initial = if (declared in 0L..MAX_AUDIO_BYTES.toLong()) {
                declared.toInt()
            } else {
                8192
            }
            val output = ByteArrayOutputStream(initial)
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_AUDIO_BYTES) {
                    throw VoiceServiceException("通用 TTS 返回的音频过大，无法播放")
                }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

    private fun readTextLimited(body: ResponseBody): String =
        body.byteStream().use { input ->
            val output = ByteArrayOutputStream(1024)
            val buffer = ByteArray(4096)
            var total = 0
            while (total < MAX_ERROR_BYTES) {
                val read = input.read(buffer, 0, minOf(buffer.size, MAX_ERROR_BYTES - total))
                if (read == -1) break
                output.write(buffer, 0, read)
                total += read
            }
            output.toByteArray().toString(Charsets.UTF_8)
        }

    private fun failure(code: Int, body: String): VoiceServiceException {
        val message = when (code) {
            400 -> "通用 TTS 请求参数不正确（400）"
            401 -> "通用 TTS API Key 无效或缺少授权（401）"
            402 -> "通用 TTS 服务提示额度不足（402）"
            403 -> "通用 TTS API Key 权限不足（403）"
            404 -> "没找到通用 TTS 接口（404），请检查服务地址"
            413 -> "朗读文字太长（413）"
            415 -> "通用 TTS 服务不支持所选音频格式（415）"
            422 -> "通用 TTS 服务无法处理该请求（422）"
            429 -> "通用 TTS 请求过于频繁（429）"
            in 500..599 -> "通用 TTS 服务暂时不可用（$code）"
            else -> "通用 TTS 请求失败（HTTP $code）"
        }
        return VoiceServiceException(message, errorDetail(body))
    }

    private fun failureFromBody(body: String): VoiceServiceException {
        val detail = errorDetail(body)
        return VoiceServiceException(
            "通用 TTS 服务返回了错误信息而不是音频" +
                detail?.let { "：$it" }.orEmpty(),
        )
    }

    private fun errorDetail(body: String): String? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null
        val message = runCatching {
            val root = Json.parseToJsonElement(trimmed) as? JsonObject
            val error = root?.get("error")
            when (error) {
                is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull
                is JsonPrimitive -> error.contentOrNull
                else -> (root?.get("message") as? JsonPrimitive)?.contentOrNull
            }
        }.getOrNull()
        return (message ?: trimmed)
            .replace(Regex("\\s+"), " ")
            .take(300)
            .takeIf { it.isNotBlank() }
    }

    companion object {
        private const val USER_AGENT = "OpenMAIC-Native"
        private const val MAX_TTS_BYTES = 250_000
        private const val MAX_AUDIO_BYTES = 16 * 1024 * 1024
        private const val MAX_ERROR_BYTES = 64 * 1024
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(240, TimeUnit.SECONDS)
            .build()
    }
}
