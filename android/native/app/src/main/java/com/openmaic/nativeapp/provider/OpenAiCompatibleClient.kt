package com.openmaic.nativeapp.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

data class ChatMessage(val role: String, val content: String)

class ProviderRequestException(
    message: String,
    val detail: String? = null,
) : Exception(message)

/**
 * Minimal OpenAI-compatible chat client: non-streaming completion for course
 * generation and SSE streaming for classroom replies.
 */
class OpenAiCompatibleClient(
    private val client: OkHttpClient = ModelConnectionTester.defaultClient(),
) {
    suspend fun chatCompletion(
        baseUrlInput: String,
        model: String,
        apiKey: String,
        messages: List<ChatMessage>,
        temperature: Double? = null,
    ): String = withContext(Dispatchers.IO) {
        val request = prepareRequest(baseUrlInput, model, apiKey, messages, temperature, stream = false)
        val body = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw ProviderRequestException(
                        providerFailureMessage(response.code),
                        readErrorDetail(response),
                    )
                }
                response.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw ProviderRequestException(
                "无法连接模型服务：请检查网络和 Base URL",
                e.message?.take(200),
            )
        }
        val content = try {
            json.decodeFromString<ChatCompletionResponse>(body)
                .choices?.firstOrNull()?.message?.content
        } catch (e: SerializationException) {
            throw ProviderRequestException("模型服务返回了无法解析的内容", e.message?.take(200))
        } catch (e: IllegalArgumentException) {
            throw ProviderRequestException("模型服务返回了无法解析的内容", e.message?.take(200))
        }
        content?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw ProviderRequestException("模型没有返回内容，请重试或换一个模型")
    }

    /**
     * Streams assistant text deltas. Providers that answer with plain JSON instead
     * of SSE are accepted and emitted as one chunk. Cancelling the collector
     * cancels the HTTP call.
     */
    fun chatCompletionStream(
        baseUrlInput: String,
        model: String,
        apiKey: String,
        messages: List<ChatMessage>,
        temperature: Double? = null,
    ): Flow<String> = callbackFlow {
        val request = try {
            prepareRequest(baseUrlInput, model, apiKey, messages, temperature, stream = true)
        } catch (e: ProviderRequestException) {
            close(e)
            return@callbackFlow
        }
        val call = client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(
                    ProviderRequestException(
                        "无法连接模型服务：请检查网络和 Base URL",
                        e.message?.take(200),
                    ),
                )
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        close(
                            ProviderRequestException(
                                providerFailureMessage(resp.code),
                                readErrorDetail(resp),
                            ),
                        )
                        return
                    }
                    try {
                        val contentType = resp.header("Content-Type").orEmpty().lowercase()
                        if (contentType.contains("text/event-stream")) {
                            val source = resp.body?.source() ?: error("响应为空")
                            while (!source.exhausted()) {
                                val line = source.readUtf8Line() ?: break
                                if (!line.startsWith("data:")) continue
                                val data = line.removePrefix("data:").trim()
                                if (data == "[DONE]") break
                                if (data.isEmpty()) continue
                                val chunk = runCatching {
                                    json.decodeFromString<StreamChunkDto>(data)
                                }.getOrNull() ?: continue
                                val delta = chunk.choices?.firstOrNull()?.delta?.content
                                if (!delta.isNullOrEmpty()) trySend(delta)
                            }
                        } else {
                            val content = parseCompletionContent(resp.body?.string().orEmpty())
                            if (content.isNullOrBlank()) {
                                close(ProviderRequestException("模型没有返回内容，请重试或换一个模型"))
                                return
                            }
                            trySend(content.trim())
                        }
                        close()
                    } catch (e: IOException) {
                        close(ProviderRequestException("读取模型输出时连接中断", e.message?.take(200)))
                    } catch (e: Exception) {
                        close(ProviderRequestException("模型服务返回了无法解析的内容", e.message?.take(200)))
                    }
                }
            }
        })
        awaitClose { call.cancel() }
    }

    private fun prepareRequest(
        baseUrlInput: String,
        model: String,
        apiKey: String,
        messages: List<ChatMessage>,
        temperature: Double?,
        stream: Boolean,
    ): Request {
        val base = BaseUrl.normalize(baseUrlInput).getOrElse {
            throw ProviderRequestException("Base URL 格式不正确", it.message)
        }
        val key = apiKey.trim()
        if (key.isEmpty()) throw ProviderRequestException("请先在「设置」里填写 API Key")
        val modelName = model.trim()
        if (modelName.isEmpty()) throw ProviderRequestException("请先在「设置」里填写模型名称")
        if (messages.isEmpty()) throw ProviderRequestException("请求内容为空")
        val payload = json.encodeToString(
            ChatCompletionRequest(
                model = modelName,
                messages = messages.map { ChatMessageDto(it.role, it.content) },
                stream = stream,
                temperature = temperature,
            ),
        )
        return Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .header("User-Agent", "OpenMAIC-Native")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun parseCompletionContent(body: String): String? = try {
        json.decodeFromString<ChatCompletionResponse>(body)
            .choices?.firstOrNull()?.message?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }
    }
}

@Serializable
private data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val stream: Boolean = false,
    val temperature: Double? = null,
)

@Serializable
private data class ChatMessageDto(val role: String, val content: String)

@Serializable
private data class ChatCompletionResponse(val choices: List<Choice>? = null)

@Serializable
private data class Choice(val message: ChatMessageContent? = null)

@Serializable
private data class ChatMessageContent(val content: String? = null)

@Serializable
private data class StreamChunkDto(val choices: List<StreamChoiceDto>? = null)

@Serializable
private data class StreamChoiceDto(val delta: StreamDeltaDto? = null)

@Serializable
private data class StreamDeltaDto(val content: String? = null)
