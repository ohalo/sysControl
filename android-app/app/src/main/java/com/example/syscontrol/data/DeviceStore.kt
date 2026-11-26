package com.example.syscontrol.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/** 设备列表持久化：token 属于敏感信息，存 EncryptedSharedPreferences。 */
class DeviceStore(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "devices",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun load(): List<Device> = prefs.getString(KEY, null)
        ?.let { runCatching { json.decodeFromString<List<Device>>(it) }.getOrElse { emptyList() } }
        ?: emptyList()

    fun add(name: String, os: OsType, ip: String, port: Int, token: String): Device {
        val device = Device(UUID.randomUUID().toString(), name, os, ip, port, token)
        save(load() + device)
        return device
    }

    fun remove(id: String) = save(load().filterNot { it.id == id })

    /** 按 id 整体替换设备（用于自动识别后纠正 OS 类型）。 */
    fun update(device: Device) = save(load().map { if (it.id == device.id) device else it })

    private fun save(list: List<Device>) {
        prefs.edit().putString(KEY, json.encodeToString(list)).apply()
    }

    companion object {
        private const val KEY = "devices"
    }
}
