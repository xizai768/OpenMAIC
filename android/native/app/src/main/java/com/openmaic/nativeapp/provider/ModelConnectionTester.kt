package com.openmaic.nativeapp.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
    val detail: String? = null,
)

/**
 * Real connectivity test against an OpenAI-compatible provider.
 *
 * First requests GET {base}/models, because it is cheap and does not consume
 * completion tokens. Providers that do not implement /models (404/405) fall back
 * to a minimal non-streaming /chat/completions request.
 */
class ModelConnectionTester(
    private val client: OkHttpClient = defaultClient(),
) {
    suspend fun test(baseUrlInput: String, model: String, apiKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val base = BaseUrl.normalize(baseUrlInput).getOrElse { error ->
                return@withContext ConnectionTestResult(false, error.message ?: "Base URL 格式不正确")
            }
            val key = apiKey.trim()
            if (key.isEmpty()) {
                return@withContext ConnectionTestResult(false, "请填写 API Key")
            }
            try {
                val modelsRequest = Request.Builder()
                    .url("$base/models")
                    .header("Authorization", "Bearer $key")
                    .header("Accept", "application/json")
                    .header("User-Agent", "OpenMAIC-Native")
                    .get()
                    .build()
                client.newCall(modelsRequest).execute().use { response ->
                    when {
                        response.isSuccessful ->
                            return@withContext ConnectionTestResult(true, "连接成功（/models 可用）")
                        response.code == 404 || response.code == 405 -> Unit
                        else -> return@withContext failureFrom(response.code, response.errorBody()?.string())
                    }
                }

                val modelName = model.trim()
                if (modelName.isEmpty()) {
                    return@withContext ConnectionTestResult(
                        false,
                        "该服务没有 /models 接口，请填写模型名称后再测试",
                    )
                }
                val body = """{"model":${jsonString(modelName)},"messages":[{"role":"user","content":"ping"}],"max_tokens":1,"stream":false}"""
                    .toRequestBody("application/json".toMediaType())
                val chatRequest = Request.Builder()
                    .url("$base/chat/completions")
                    .header("Authorization", "Bearer $key")
                    .header("Accept", "application/json")
                    .header("User-Agent", "OpenMAIC-Native")
                    .post(body)
                    .build()
                client.newCall(chatRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        ConnectionTestResult(true, "连接成功（对话接口可用）")
                    } else {
                        failureFrom(response.code, response.errorBody()?.string())
                    }
                }
            } catch (e: IOException) {
                ConnectionTestResult(
                    false,
                    "无法连接模型服务：请检查网络和 Base URL",
                    e.message?.take(200),
                )
            } catch (e: IllegalArgumentException) {
                ConnectionTestResult(false, "请求配置不正确", e.message?.take(200))
            }
        }

    private fun failureFrom(status: Int, body: String?): ConnectionTestResult {
        val message = when {
            status == 401 -> "API Key 无效或未授权（401）"
            status == 403 -> "没有访问权限（403），请检查 Key 的权限或账户状态"
            status == 404 -> "接口不存在（404），请检查 Base URL 是否包含正确路径（如 /v1）"
            status == 405 -> "请求方法不被支持（405），请检查 Base URL"
            status == 429 -> "请求被限流或额度不足（429），请稍后再试"
            status in 500..599 -> "模型服务暂时不可用（$status），请稍后再试"
            else -> "请求失败（HTTP $status）"
        }
        return ConnectionTestResult(
            false,
            message,
            body?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
        )
    }

    private fun jsonString(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }
}
