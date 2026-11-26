package com.example.syscontrol.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.syscontrol.R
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

    private fun str(resId: Int, vararg args: Any): String =
        getApplication<Application>().getString(resId, *args)

    // ---------- 设备增删 ----------

    fun addDevice(name: String, os: OsType, ip: String, port: Int, token: String) {
        if (name.isBlank() || ip.isBlank() || token.isBlank()) {
            toast(R.string.msg_input_required)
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
                    val online = mutableSetOf<String>()
                    var changed = false
                    for (d in devices) {
                        val platform = client.health(d)
                        if (platform != null) online += d.id
                        // 「自动识别」（OTHER）设备：首次 /health 解析 platform 自动纠正 OS
                        if (platform != null && d.os == OsType.OTHER) {
                            val detected = OsType.fromPlatform(platform)
                            if (detected != OsType.OTHER) {
                                store.update(d.copy(os = detected))
                                changed = true
                            }
                        }
                    }
                    _state.value = _state.value.copy(
                        online = online,
                        devices = if (changed) store.load() else _state.value.devices,
                    )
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
                ShutdownResult.Success -> toast(R.string.msg_shutdown_sent, device.name)
                is ShutdownResult.Error -> toast(R.string.msg_shutdown_failed, device.name, errText(r))
            }
            _state.value = _state.value.copy(busy = _state.value.busy - device.id)
        }
    }

    /** 一键全部关机：并发请求所有在线设备，单台失败不影响其他。 */
    fun shutdownAll() {
        viewModelScope.launch {
            val targets = _state.value.devices.filter { it.id in _state.value.online }
            if (targets.isEmpty()) {
                toast(R.string.msg_no_online_devices)
                return@launch
            }
            _state.value = _state.value.copy(busy = _state.value.busy + targets.map { it.id }.toSet())
            val results = targets.map { d ->
                async(Dispatchers.IO) { d to client.shutdown(d) }
            }.awaitAll()
            results.forEach { (d, r) ->
                when (r) {
                    ShutdownResult.Success -> toast(R.string.msg_shutdown_sent, d.name)
                    is ShutdownResult.Error -> toast(R.string.msg_shutdown_failed, d.name, errText(r))
                }
            }
            _state.value = _state.value.copy(busy = _state.value.busy - targets.map { it.id }.toSet())
        }
    }

    private fun errText(e: ShutdownResult.Error): String = when (e.kind) {
        ShutdownResult.Kind.TOKEN -> str(R.string.err_token)
        ShutdownResult.Kind.FORBIDDEN -> str(R.string.err_forbidden)
        ShutdownResult.Kind.HTTP -> str(R.string.err_http, e.detail ?: "")
        ShutdownResult.Kind.NETWORK -> str(R.string.err_network, e.detail ?: "")
    }

    private fun toast(resId: Int, vararg args: Any) {
        toastStr(str(resId, *args))
    }

    private fun toastStr(msg: String) {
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
