package com.example.syscontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.syscontrol.R
import com.example.syscontrol.data.OsType

/**
 * 添加设备对话框。token 由用户在配对时手动输入。
 * 从 mDNS 发现结果进入时预填 name/os/ip/port（os 由 TXT platform 自动带出），
 * 手动添加默认「自动识别」(OTHER)，保存后首次 /health 解析 platform 自动纠正。
 */
@Composable
fun AddDeviceDialog(
    initialName: String = "",
    initialOs: OsType = OsType.OTHER,
    initialIp: String = "",
    initialPort: Int = 5000,
    onDismiss: () -> Unit,
    onConfirm: (name: String, os: OsType, ip: String, port: Int, token: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var os by remember { mutableStateOf(initialOs) }
    var ip by remember { mutableStateOf(initialIp) }
    var port by remember { mutableStateOf(initialPort.toString()) }
    var token by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // OS 选择器：自动识别 / Windows / macOS / Linux（飞牛OS），两行两列避免窄屏挤压
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OsOption(OsType.OTHER, os, Modifier.weight(1f)) { os = OsType.OTHER }
                    OsOption(OsType.WIN, os, Modifier.weight(1f)) { os = OsType.WIN }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OsOption(OsType.MAC, os, Modifier.weight(1f)) { os = OsType.MAC }
                    OsOption(OsType.LINUX, os, Modifier.weight(1f)) { os = OsType.LINUX }
                }
                Text(
                    stringResource(R.string.auto_detect_note),
                    style = MaterialTheme.typography.bodySmall,
                )

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text(stringResource(R.string.field_ip)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text(stringResource(R.string.field_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.field_token)) },
                    supportingText = { Text(stringResource(R.string.token_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(name, os, ip, port.toIntOrNull() ?: 5000, token)
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun OsOption(
    option: OsType,
    selected: OsType,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
) {
    if (option == selected) {
        FilledTonalButton(onClick = onSelect, modifier = modifier) {
            Text(option.displayName())
        }
    } else {
        OutlinedButton(onClick = onSelect, modifier = modifier) {
            Text(option.displayName())
        }
    }
}

/** 最近操作结果条，只显示最新一条。 */
@Composable
fun MessageBar(messages: List<String>, modifier: Modifier = Modifier) {
    messages.lastOrNull()?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            modifier = modifier.fillMaxWidth(),
        )
    }
}
