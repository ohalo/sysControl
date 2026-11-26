package com.example.syscontrol.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

sealed class ShutdownResult {
    object Success : ShutdownResult()
    data class Error(val message: String) : ShutdownResult()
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
                    resp.code == 401 -> ShutdownResult.Error("Token 错误 (401)")
                    resp.code == 403 -> ShutdownResult.Error("IP 未授权 (403)")
                    else -> ShutdownResult.Error("HTTP ${resp.code}")
                }
            }
        }.getOrElse { ShutdownResult.Error("连接失败: ${it.message}") }
    }

    suspend fun health(d: Device): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(
                Request.Builder()
                    .url("http://${d.ip}:${d.port}/health")
                    .get()
                    .build(),
            ).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }
}
