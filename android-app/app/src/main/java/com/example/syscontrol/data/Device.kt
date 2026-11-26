package com.example.syscontrol.data

import kotlinx.serialization.Serializable

/**
 * 被控端 OS 类型。
 * OTHER 兼任「自动识别」：手动添加时默认 OTHER，健康轮询拿到 platform 后自动纠正。
 */
@Serializable
enum class OsType {
    WIN, MAC, LINUX, OTHER;

    companion object {
        /**
         * platform 字符串（mDNS TXT 广播 / /health 返回）→ OS 类型。
         * 修复点：旧逻辑「非 windows 即 MAC」会把 Linux / 飞牛OS NAS 误判成 macOS。
         */
        fun fromPlatform(platform: String): OsType {
            val p = platform.lowercase()
            return when {
                "windows" in p -> WIN
                "darwin" in p || "mac" in p -> MAC
                "linux" in p || "fnos" in p -> LINUX
                else -> OTHER
            }
        }
    }
}

@Serializable
data class Device(
    val id: String,
    val name: String,
    val os: OsType,
    val ip: String,
    val port: Int = 5000,
    val token: String,
)
