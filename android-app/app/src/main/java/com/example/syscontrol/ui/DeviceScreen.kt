package com.example.syscontrol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.syscontrol.R
import com.example.syscontrol.data.Device
import com.example.syscontrol.data.OsType
import com.example.syscontrol.net.DiscoveredDevice

// 设计规范色（见《Android 端 UI/UX 适配规范》）：Google 四色体系
private val OnlineGreen = Color(0xFF34A853)
private val OnlineGreenDark = Color(0xFF188038)
private val OnlineGreenBg = Color(0xFFE6F4EA)
private val OfflineGray = Color(0xFF9AA0A6)
private val OfflineTextGray = Color(0xFF5F6368)
private val OfflineBgGray = Color(0xFFF1F3F4)
private val DangerRed = Color(0xFFEA4335)
private val Blue = Color(0xFF1A73E8)
private val BlueBg = Color(0xFFE8F0FE)

/** OS 类型 → 当前语言的显示名。 */
@Composable
fun OsType.displayName(): String = stringResource(
    when (this) {
        OsType.WIN -> R.string.os_windows
        OsType.MAC -> R.string.os_macos
        OsType.LINUX -> R.string.os_linux
        OsType.OTHER -> R.string.os_auto
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(vm: DeviceViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var pairingTarget by remember { mutableStateOf<DiscoveredDevice?>(null) }
    var deleteTarget by remember { mutableStateOf<Device?>(null) }

    val onlineCount = state.devices.count { it.id in state.online }

    Scaffold(
        topBar = {
            // 改版说明 #2：顶栏精简为「扫描 / 添加」两个图标按钮（40dp+ 热区）
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = { vm.toggleDiscovery() }) {
                        if (state.discovering) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.scan_devices))
                        }
                    }
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_device))
                    }
                },
            )
        },
        bottomBar = {
            // 改版说明 #1：主操作「一键全部关机」下沉到底部固定 CTA（拇指热区 + 危险色语义）
            Box(Modifier.padding(16.dp)) {
                Button(
                    onClick = { vm.shutdownAll() },
                    enabled = onlineCount > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DangerRed,
                        contentColor = Color.White,
                        disabledContainerColor = OfflineBgGray,
                        disabledContentColor = OfflineGray,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text(
                        text = stringResource(R.string.shutdown_all_count, onlineCount),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            MessageBar(state.messages, Modifier.padding(vertical = 4.dp))

            if (state.discovering) {
                Text(
                    stringResource(R.string.scanning_mdns),
                    style = MaterialTheme.typography.bodySmall,
                    color = Blue,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }

            if (state.discovered.isNotEmpty()) {
                Text(
                    stringResource(R.string.discovered_devices, state.discovered.size),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                state.discovered.forEach { d ->
                    DiscoveredCard(
                        device = d,
                        onClick = { pairingTarget = d },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            if (state.devices.isEmpty()) {
                // 改版说明 #5：空状态重设计 —— 标题 + 说明 + 双按钮引导
                EmptyState(
                    onScan = { vm.toggleDiscovery() },
                    onAdd = { showAdd = true },
                    modifier = Modifier.fillMaxSize(),
                )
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
                            onDelete = { deleteTarget = device },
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

    // 改版说明 #4：删除加二次确认，防误触
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_message, target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.removeDevice(target.id)
                    deleteTarget = null
                }) { Text(stringResource(R.string.confirm), color = DangerRed) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun DiscoveredCard(device: DiscoveredDevice, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = CardDefaults.outlinedCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(device.hostName, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${device.ip}:${device.port}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            StatusChip(text = device.osType.displayName(), bg = BlueBg, fg = Blue)
        }
    }
}

@Composable
private fun EmptyState(onScan: () -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.no_devices_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.no_devices_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = OfflineTextGray,
            textAlign = TextAlign.Center,
            lineHeight = 22.sp,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onScan,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.scan_devices)) }
            OutlinedButton(
                onClick = onAdd,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.add_manually)) }
        }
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
        // 改版说明 #3：卡片分层 —— 状态点 / 名称 / 状态胶囊 / 地址各归其位，高度自适应
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = if (online) OnlineGreen else OfflineGray,
                    shape = CircleShape,
                    modifier = Modifier.size(10.dp),
                ) {}
                Spacer(Modifier.width(8.dp))
                Text(
                    device.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = stringResource(if (online) R.string.online else R.string.offline),
                    bg = if (online) OnlineGreenBg else OfflineBgGray,
                    fg = if (online) OnlineGreenDark else OfflineTextGray,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${device.os.displayName()} · ${device.ip}:${device.port}",
                style = MaterialTheme.typography.bodySmall,
                color = OfflineTextGray,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilledTonalButton(
                    onClick = onShutdown,
                    enabled = online && !busy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.shutdown))
                    } else {
                        Text(stringResource(R.string.shutdown))
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDelete, enabled = !busy) {
                    Text(stringResource(R.string.delete), color = DangerRed)
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, bg: Color, fg: Color) {
    Box(
        Modifier
            .background(bg, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = fg)
    }
}
