package com.openmaic.nativeapp.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

data class ChatMessage(val role: String, val content: String)

class ProviderRequestException(
    message: String,
    val detail: String? = null,
) : Exception(message)

/**
 * Minimal non-streaming OpenAI-compatible chat client. Streaming arrives with the
 * classroom milestone.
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
                temperature = temperature,
            ),
        )
        val request = Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .header("User-Agent", "OpenMAIC-Native")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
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
