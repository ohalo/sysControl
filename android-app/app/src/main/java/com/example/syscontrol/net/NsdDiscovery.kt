package com.example.syscontrol.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.syscontrol.data.OsType
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

data class DiscoveredDevice(
    val hostName: String,
    val platform: String,
    val ip: String,
    val port: Int,
) {
    val osType: OsType
        get() = if (platform.contains("windows", ignoreCase = true)) OsType.WIN else OsType.MAC
}

/**
 * 浏览 `_shutdown._tcp` 发现局域网内的关机 Agent。
 * NsdManager 限制同一时刻只能有一个 resolve，因此 resolve 走串行队列。
 */
class NsdDiscovery(context: Context) {

    private val nsd = context.applicationContext
        .getSystemService(Context.NSD_SERVICE) as NsdManager

    private val pending = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolving = AtomicBoolean(false)
    private var listener: NsdManager.DiscoveryListener? = null

    fun start(onFound: (DiscoveredDevice) -> Unit) {
        stop()
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String?) {}
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            override fun onDiscoveryStopped(serviceType: String?) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                pending.add(service)
                drain(onFound)
            }
            override fun onServiceLost(service: NsdServiceInfo) {}
        }
        listener = l
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    private fun drain(onFound: (DiscoveredDevice) -> Unit) {
        if (!resolving.compareAndSet(false, true)) return
        val si = pending.poll()
        if (si == null) {
            resolving.set(false)
            return
        }
        try {
            nsd.resolveService(si, object : NsdManager.ResolveListener {
                override fun onResolveFailed(service: NsdServiceInfo?, errorCode: Int) {
                    resolving.set(false)
                    drain(onFound)
                }

                override fun onServiceResolved(service: NsdServiceInfo) {
                    resolving.set(false)
                    val attrs = service.attributes ?: emptyMap()
                    val platform = attrs["platform"]?.decodeToString().orEmpty()
                    val host = attrs["host"]?.decodeToString().orEmpty()
                    // 链路本地 IPv6 会带 %wlan0 作用域后缀，对发 HTTP 请求没用，过滤掉
                    val addr = runCatching { service.host?.hostAddress }.getOrNull()
                    if (!addr.isNullOrEmpty() && !addr.contains("%")) {
                        onFound(
                            DiscoveredDevice(
                                hostName = host.ifBlank { service.serviceName },
                                platform = platform,
                                ip = addr,
                                port = service.port,
                            ),
                        )
                    }
                    drain(onFound)
                }
            })
        } catch (_: IllegalStateException) {
            resolving.set(false)
        }
    }

    fun stop() {
        listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        listener = null
        pending.clear()
        resolving.set(false)
    }

    companion object {
        private const val SERVICE_TYPE = "_shutdown._tcp."
    }
}
