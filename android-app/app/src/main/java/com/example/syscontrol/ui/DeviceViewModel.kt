package com.example.syscontrol.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.syscontrol.data.Device
import com.example.syscontrol.data.DeviceStore
import com.example.syscontrol.data.OsType
import com.example.syscontrol.data.ShutdownClient
import com.example.syscontrol.data.ShutdownResult
import com.example.syscontrol.net.DiscoveredDevice
import com.example.syscontrol.net.NsdDiscovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class UiState(
    val devices: List<Device> = emptyList(),
    val online: Set<String> = emptySet(),                 // device ids
    val discovered: List<DiscoveredDevice> = emptyList(),
    val discovering: Boolean = false,
    val busy: Set<String> = emptySet(),                   // 正在发关机请求的 ids
    val messages: List<String> = emptyList(),             // 最近的操作结果，UI 直接展示
)

class DeviceViewModel(app: Application) : AndroidViewModel(app) {

    private val store = DeviceStore(app)
    private val client = ShutdownClient()
    private val nsd = NsdDiscovery(app)

    private val _state = MutableStateFlow(UiState(devices = store.load()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var healthJob: Job? = null
    private var discoverJob: Job? = null

    init {
        startHealthPolling()
    }

    // ---------- 设备增删 ----------

    fun addDevice(name: String, os: OsType, ip: String, port: Int, token: String) {
        if (name.isBlank() || ip.isBlank() || token.isBlank()) {
            toast("名称 / IP / Token 不能为空")
            return
        }
        store.add(name.trim(), os, ip.trim(), port, token.trim())
        _state.value = _state.value.copy(devices = store.load())
    }

    fun removeDevice(id: String) {
        store.remove(id)
        _state.value = _state.value.copy(devices = store.load())
    }

    fun addDiscovered(d: DiscoveredDevice, token: String) {
        addDevice(d.hostName, d.osType, d.ip, d.port, token)
        _state.value = _state.value.copy(
            discovered = _state.value.discovered.filterNot { it.ip == d.ip && it.port == d.port },
        )
    }

    // ---------- mDNS 发现 ----------

    fun toggleDiscovery() {
        if (_state.value.discovering) {
            nsd.stop()
            discoverJob?.cancel()
            _state.value = _state.value.copy(discovering = false)
        } else {
            _state.value = _state.value.copy(discovering = true, discovered = emptyList())
            discoverJob = viewModelScope.launch(Dispatchers.Main) {
                nsd.start { found ->
                    if (_state.value.discovered.none { it.ip == found.ip && it.port == found.port }) {
                        _state.value = _state.value.copy(discovered = _state.value.discovered + found)
                    }
                }
            }
        }
    }

    // ---------- 健康轮询 ----------

    private fun startHealthPolling() {
        healthJob?.cancel()
        healthJob = viewModelScope.launch {
            while (isActive) {
                val devices = _state.value.devices
                if (devices.isNotEmpty()) {
                    val online = devices.filter { client.health(it) }.map { it.id }.toSet()
                    _state.value = _state.value.copy(online = online)
                }
                delay(HEALTH_INTERVAL_MS)
            }
        }
    }

    // ---------- 关机 ----------

    fun shutdownOne(device: Device) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = _state.value.busy + device.id)
            when (val r = client.shutdown(device)) {
                ShutdownResult.Success -> toast("${device.name}: 关机指令已送达")
                is ShutdownResult.Error -> toast("${device.name}: ${r.message}")
            }
            _state.value = _state.value.copy(busy = _state.value.busy - device.id)
        }
    }

    /** 一键全部关机：并发请求所有在线设备，单台失败不影响其他。 */
    fun shutdownAll() {
        viewModelScope.launch {
            val targets = _state.value.devices.filter { it.id in _state.value.online }
            if (targets.isEmpty()) {
                toast("没有在线设备")
                return@launch
            }
            _state.value = _state.value.copy(busy = _state.value.busy + targets.map { it.id }.toSet())
            val results = targets.map { d ->
                async(Dispatchers.IO) { d to client.shutdown(d) }
            }.awaitAll()
            results.forEach { (d, r) ->
                when (r) {
                    ShutdownResult.Success -> toast("${d.name}: 关机指令已送达")
                    is ShutdownResult.Error -> toast("${d.name}: ${r.message}")
                }
            }
            _state.value = _state.value.copy(busy = _state.value.busy - targets.map { it.id }.toSet())
        }
    }

    private fun toast(msg: String) {
        _state.value = _state.value.copy(messages = (_state.value.messages + msg).takeLast(6))
    }

    override fun onCleared() {
        nsd.stop()
        healthJob?.cancel()
        discoverJob?.cancel()
    }

    companion object {
        private const val HEALTH_INTERVAL_MS = 5_000L
    }
}
