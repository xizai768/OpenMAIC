package com.openmaic.nativeapp.provider

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Normalizes a user-entered OpenAI-compatible base URL.
 *
 * Accepts a missing scheme (assumes https), strips trailing slashes, and strips
 * common endpoint suffixes (/models, /chat/completions) so users can paste either
 * an API root or a full endpoint URL.
 */
object BaseUrl {
    fun normalize(raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("请填写 Base URL"))
        if (trimmed.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("Base URL 不能包含空白字符"))
        }
        val hasScheme = trimmed.contains("://")
        if (hasScheme) {
            val scheme = trimmed.substringBefore("://").lowercase()
            if (scheme != "http" && scheme != "https") {
                return Result.failure(IllegalArgumentException("Base URL 只支持 http 或 https"))
            }
        }
        val withScheme = if (hasScheme) trimmed else "https://$trimmed"
        val url = withScheme.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Base URL 格式不正确"))
        if (url.query != null || url.fragment != null) {
            return Result.failure(IllegalArgumentException("Base URL 不能带查询参数或 # 片段"))
        }
        var path = url.encodedPath.trimEnd('/')
        for (suffix in listOf("/chat/completions", "/models")) {
            if (path.endsWith(suffix)) {
                path = path.removeSuffix(suffix)
                break
            }
        }
        val cleaned = url.newBuilder()
            .encodedPath(path.ifEmpty { "/" })
            .query(null)
            .fragment(null)
            .build()
        return Result.success(cleaned.toString().trimEnd('/'))
    }
}
