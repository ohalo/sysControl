package com.example.syscontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.syscontrol.data.Device
import com.example.syscontrol.net.DiscoveredDevice

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(vm: DeviceViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var pairingTarget by remember { mutableStateOf<DiscoveredDevice?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SysControl") },
                actions = {
                    Button(
                        onClick = { vm.shutdownAll() },
                        enabled = state.devices.isNotEmpty(),
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text("一键全部关机") }
                    OutlinedButton(
                        onClick = { vm.toggleDiscovery() },
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        if (state.discovering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("停止发现")
                        } else {
                            Text("扫描设备")
                        }
                    }
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "添加设备")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
        ) {
            MessageBar(state.messages)

            if (state.discovered.isNotEmpty()) {
                Text(
                    "发现 ${state.discovered.size} 台设备（点击配对）",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                state.discovered.forEach { d ->
                    Card(
                        onClick = { pairingTarget = d },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Text("${d.hostName} (${d.platform})", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.weight(1f))
                            Text("${d.ip}:${d.port}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (state.devices.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("还没有设备。点右上角 + 手动添加，或「扫描设备」自动发现。")
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.devices, key = { it.id }) { device ->
                        DeviceCard(
                            device = device,
                            online = device.id in state.online,
                            busy = device.id in state.busy,
                            onShutdown = { vm.shutdownOne(device) },
                            onDelete = { vm.removeDevice(device.id) },
                        )
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddDeviceDialog(
            onDismiss = { showAdd = false },
            onConfirm = { name, os, ip, port, token ->
                vm.addDevice(name, os, ip, port, token)
                showAdd = false
            },
        )
    }

    pairingTarget?.let { target ->
        AddDeviceDialog(
            initialName = target.hostName,
            initialOs = target.osType,
            initialIp = target.ip,
            initialPort = target.port,
            onDismiss = { pairingTarget = null },
            onConfirm = { name, os, ip, port, token ->
                vm.addDevice(name, os, ip, port, token)
                pairingTarget = null
            },
        )
    }
}

@Composable
private fun DeviceCard(
    device: Device,
    online: Boolean,
    busy: Boolean,
    onShutdown: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            // 在线状态点
            Surface(
                color = if (online) Color(0xFF2E7D32) else Color(0xFF9E9E9E),
                shape = CircleShape,
                modifier = Modifier.size(12.dp),
            ) {}

            Spacer(Modifier.width(10.dp))

            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${device.os.label} · ${device.ip}:${device.port} · ${if (online) "在线" else "离线"}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            FilledTonalButton(
                onClick = onShutdown,
                enabled = online && !busy,
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("关机")
                }
            }

            TextButton(onClick = onDelete) { Text("删除") }
        }
    }
}
