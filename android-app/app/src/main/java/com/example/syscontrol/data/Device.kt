package com.example.syscontrol.data

import kotlinx.serialization.Serializable

@Serializable
enum class OsType {
    WIN, MAC;

    val label: String get() = if (this == WIN) "Windows" else "macOS"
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
