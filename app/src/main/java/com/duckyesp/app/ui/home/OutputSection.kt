package com.duckyesp.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.duckyesp.app.domain.protocol.BleHost
import com.duckyesp.app.domain.protocol.DeviceDefaults
import com.duckyesp.app.domain.protocol.OutputMode
import com.duckyesp.app.ui.components.ConfirmDialog
import com.duckyesp.app.ui.components.Format
import com.duckyesp.app.ui.components.SectionCard

@Composable
fun OutputSection(
    state: HomeUiState,
    onMode: (OutputMode) -> Unit,
    onBleName: (String) -> Unit,
    onKick: (String) -> Unit,
    onKickAll: () -> Unit
) {
    val locked = state.busy || state.running || state.phase != RunPhase.IDLE
    SectionCard(title = "Output") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.mode == OutputMode.USB,
                onClick = { onMode(OutputMode.USB) },
                enabled = !locked,
                leadingIcon = { Icon(Icons.Filled.Usb, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("USB") }
            )
            FilterChip(
                selected = state.mode == OutputMode.BLE,
                onClick = { onMode(OutputMode.BLE) },
                enabled = !locked,
                leadingIcon = { Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("Bluetooth") }
            )
        }
        Spacer(Modifier.height(12.dp))
        if (state.mode == OutputMode.USB) {
            UsbPanel(state)
        } else {
            BlePanel(state, locked, onBleName, onKick, onKickAll)
        }
    }
}

@Composable
private fun UsbPanel(state: HomeUiState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Filled.Usb, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(
                if (state.connected && state.status.usbReady) "Plugged in and ready" else "Waiting for the computer",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Plug the ${state.deviceName} USB port into the target computer. The script is typed through the cable as a USB keyboard.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BlePanel(
    state: HomeUiState,
    locked: Boolean,
    onBleName: (String) -> Unit,
    onKick: (String) -> Unit,
    onKickAll: () -> Unit
) {
    var draft by remember(state.bleName) { mutableStateOf(state.bleName) }
    var kicking by remember { mutableStateOf<BleHost?>(null) }
    var kickingAll by remember { mutableStateOf(false) }
    val trimmed = draft.trim()
    val valid = DeviceDefaults.isValidName(trimmed)

    Text(
        "The device shows up as a Bluetooth keyboard with this name. Pair the target computer with it, then press Start.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it.take(DeviceDefaults.MAX_NAME_LENGTH) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("Bluetooth name") },
        isError = !valid,
        supportingText = {
            Text(if (valid) "${trimmed.length}/${DeviceDefaults.MAX_NAME_LENGTH}" else "Letters, digits, spaces, _ and - only")
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
    )
    Button(
        onClick = { onBleName(trimmed) },
        enabled = valid && trimmed != state.bleName && !locked
    ) { Text("Apply name") }

    Spacer(Modifier.height(16.dp))
    HorizontalDivider()
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Connected computers", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (state.hosts.size > 1) {
            TextButton(onClick = { kickingAll = true }, enabled = !state.busy) { Text("Kick all") }
        }
    }
    if (!state.connected) {
        Text(
            "Connect the app to the device to see who is connected.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else if (state.hosts.isEmpty()) {
        Text(
            "Nobody is connected. Open Bluetooth settings on the target computer and pair with \"${state.bleName}\".",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        state.hosts.forEach { host ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Filled.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(host.address, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Connected ${Format.elapsed(host.connectedSeconds * 1000)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = { kicking = host }, enabled = !state.busy) { Text("Kick") }
            }
        }
    }

    kicking?.let { host ->
        ConfirmDialog(
            title = "Disconnect this computer?",
            message = "${host.address} is removed from the device and cannot reconnect for two minutes. A running script stops. The next person can then pair.",
            confirmLabel = "Kick",
            destructive = true,
            onConfirm = {
                kicking = null
                onKick(host.address)
            },
            onDismiss = { kicking = null }
        )
    }
    if (kickingAll) {
        ConfirmDialog(
            title = "Disconnect everyone?",
            message = "All connected computers are removed and cannot reconnect for two minutes. A running script stops.",
            confirmLabel = "Kick all",
            destructive = true,
            onConfirm = {
                kickingAll = false
                onKickAll()
            },
            onDismiss = { kickingAll = false }
        )
    }
}
