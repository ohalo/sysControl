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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.syscontrol.data.OsType

/**
 * 手动添加设备对话框。token 由用户在配对时手动输入。
 * 从 mDNS 发现结果进入时预填 name/os/ip/port，token 仍需手填。
 */
@Composable
fun AddDeviceDialog(
    initialName: String = "",
    initialOs: OsType = OsType.WIN,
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
        title = { Text("添加设备") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OsType.entries.forEach { option ->
                        if (option == os) {
                            FilledTonalButton(
                                onClick = { os = option },
                                modifier = Modifier.weight(1f),
                            ) { Text(option.label) }
                        } else {
                            OutlinedButton(
                                onClick = { os = option },
                                modifier = Modifier.weight(1f),
                            ) { Text(option.label) }
                        }
                    }
                }

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("IP 地址") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("端口") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Token") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(name, os, ip, port.toIntOrNull() ?: 5000, token)
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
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
