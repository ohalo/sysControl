package com.example.syscontrol.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 关机结果。Error 携带 kind 而非中文文案，由 ViewModel 按 locale 转成字符串（i18n）。
 */
sealed class ShutdownResult {
    object Success : ShutdownResult()
    data class Error(val kind: Kind, val detail: String? = null) : ShutdownResult()

    enum class Kind { TOKEN, FORBIDDEN, HTTP, NETWORK }
}

class ShutdownClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /** 注意：Agent 先返回 200 再延迟关机，不要以"连接被断开"判断失败。 */
    suspend fun shutdown(d: Device): ShutdownResult = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(
                Request.Builder()
                    .url("http://${d.ip}:${d.port}/shutdown")
                    .post("".toRequestBody(null))
                    .header("X-Token", d.token)
                    .build(),
            ).execute().use { resp ->
                when {
                    resp.isSuccessful -> ShutdownResult.Success
                    resp.code == 401 -> ShutdownResult.Error(ShutdownResult.Kind.TOKEN)
                    resp.code == 403 -> ShutdownResult.Error(ShutdownResult.Kind.FORBIDDEN)
                    else -> ShutdownResult.Error(ShutdownResult.Kind.HTTP, resp.code.toString())
                }
            }
        }.getOrElse { ShutdownResult.Error(ShutdownResult.Kind.NETWORK, it.message) }
    }

    /**
     * 健康探测。成功返回 /health JSON 里的 platform 字段（缺失时为空串），
     * 失败（离线 / 超时 / 非 2xx）返回 null。platform 用于「自动识别」纠正 OS 类型。
     */
    suspend fun health(d: Device): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(
                Request.Builder()
                    .url("http://${d.ip}:${d.port}/health")
                    .get()
                    .build(),
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                runCatching {
                    Json.parseToJsonElement(body).jsonObject["platform"]?.jsonPrimitive?.content
                }.getOrNull() ?: ""
            }
        }.getOrNull()
    }
}
