package com.openmaic.nativeapp.provider

import okhttp3.Response

internal fun providerFailureMessage(status: Int): String = when {
    status == 401 -> "API Key 无效或未授权（401）"
    status == 403 -> "没有访问权限（403），请检查 Key 的权限或账户状态"
    status == 404 -> "接口不存在（404），请检查 Base URL 是否包含正确路径（如 /v1）"
    status == 405 -> "请求方法不被支持（405），请检查 Base URL"
    status == 429 -> "请求被限流或额度不足（429），请稍后再试"
    status in 500..599 -> "模型服务暂时不可用（$status），请稍后再试"
    else -> "请求失败（HTTP $status）"
}

internal fun readErrorDetail(response: Response): String? =
    runCatching { response.body?.string()?.trim()?.take(300)?.takeIf { it.isNotEmpty() } }
        .getOrNull()
