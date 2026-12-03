package com.duckyesp.app.ui.device

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duckyesp.app.data.ConnectionState
import com.duckyesp.app.data.ble.BlePermissions
import com.duckyesp.app.data.ble.DiscoveredDevice
import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.ui.LocalViewModelFactory
import com.duckyesp.app.ui.components.ConfirmDialog
import com.duckyesp.app.ui.components.EmptyState
import com.duckyesp.app.ui.components.ErrorBanner
import com.duckyesp.app.ui.components.InfoRow
import com.duckyesp.app.ui.components.SectionCard
import com.duckyesp.app.ui.components.SignalBars
import com.duckyesp.app.ui.components.UpdateBanner

@Composable
fun DeviceScreen() {
    val vm: DeviceViewModel = viewModel(factory = LocalViewModelFactory.current)
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.startScan()
    }
    val enableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.clearScanError()
        vm.startScan()
    }

    fun scan() {
        if (BlePermissions.hasAll(context)) vm.startScan() else permissionLauncher.launch(BlePermissions.required())
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.dismissMessage()
        }
    }

    LaunchedEffect(state.firmware.error) {
        val message = state.firmware.error
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.clearFirmwareError()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Device", style = MaterialTheme.typography.headlineLarge)
            when (val connection = state.connection) {
                is ConnectionState.Connected -> ConnectedSection(state, connection, vm)
                is ConnectionState.Connecting -> SectionCard {
                    Text("${connection.stage}…", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = vm::disconnect) { Text("Cancel") }
                }
                else -> {
                    if (connection is ConnectionState.NeedsPin) {
                        PinSection(connection.reason, onSubmit = { vm.connect(connection.address, it) }, onCancel = vm::disconnect)
                    }
                    if (connection is ConnectionState.Failed) {
                        ErrorBanner(
                            message = connection.error.message ?: "Connection failed",
                            actionLabel = "Retry",
                            onAction = vm::reconnect
                        )
                    }
                    ScanSection(
                        state = state,
                        onScan = ::scan,
                        onStop = vm::stopScan,
                        onConnect = { vm.connect(it.address) },
                        onEnableBluetooth = { enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                        onRequestPermission = { permissionLauncher.launch(BlePermissions.required()) },
                        onDismissError = vm::clearScanError
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedSection(state: DeviceUiState, connection: ConnectionState.Connected, vm: DeviceViewModel) {
    val info = state.info
    var renaming by remember { mutableStateOf(false) }
    var changingPin by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var delayDraft by remember(info?.typingDelayMs) { mutableFloatStateOf((info?.typingDelayMs ?: 10).toFloat()) }

    val uriHandler = LocalUriHandler.current
    state.firmware.available?.takeIf { state.firmware.showBanner }?.let { release ->
        UpdateBanner(
            title = "Firmware ${release.version} is available",
            message = "This device runs ${state.firmware.installed ?: "an unknown version"}. Update it with the DuckyESP web flasher.",
            actionLabel = "View release",
            onAction = { runCatching { uriHandler.openUri(release.url) } },
            onDismiss = { vm.dismissFirmware(release.version.toString()) }
        )
    }

    SectionCard {
        Text(connection.name.ifBlank { "DuckyESP" }, style = MaterialTheme.typography.headlineSmall)
        Text("Connected", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        InfoRow("Address", connection.address)
        if (info != null) {
            InfoRow("Firmware", info.firmwareVersion)
            InfoRow("Latest release", state.firmware.latest?.version?.toString() ?: "Not checked yet")
            TextButton(onClick = vm::checkFirmware, enabled = !state.firmware.checking) {
                Text(if (state.firmware.checking) "Checking…" else "Check for updates")
            }
            InfoRow("Protocol", "v${info.protocolVersion}")
            InfoRow("USB host", if (state.status.usbReady) "Ready" else "Not detected")
            info.batteryPercent?.let { InfoRow("Battery", "$it %") }
            InfoRow("Script slot", "${info.scriptBytes} / ${info.maxScriptBytes} bytes")
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = vm::disconnect) { Text("Disconnect") }
            OutlinedButton(onClick = { forgetting = true }) { Text("Forget") }
        }
    }

    if (info != null) {
        SectionCard(title = "Device settings") {
            Text("Keyboard layout on device", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyboardLayout.entries.forEach {
                    FilterChip(
                        selected = info.layout == it,
                        onClick = { vm.setLayout(it) },
                        enabled = !state.busy && !state.status.state.isActive,
                        label = { Text(it.displayName) }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Default typing delay: ${delayDraft.toInt()} ms", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = delayDraft,
                onValueChange = { delayDraft = it },
                onValueChangeFinished = { vm.setTypingDelay(delayDraft.toInt()) },
                valueRange = 0f..200f,
                enabled = !state.busy
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { renaming = true }, enabled = !state.busy) { Text("Rename") }
                OutlinedButton(onClick = { changingPin = true }, enabled = !state.busy) { Text("Change PIN") }
            }
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(connection.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename device") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it.take(24) }, singleLine = true, label = { Text("Name") })
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renaming = false
                        vm.rename(name)
                    },
                    enabled = name.isNotBlank()
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } }
        )
    }
    if (changingPin) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { changingPin = false },
            title = { Text("Change PIN") },
            text = {
                Column {
                    Text("Choose a new 6-digit PIN. It is stored on the device and on this phone.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                        singleLine = true,
                        label = { Text("New PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        changingPin = false
                        vm.changePin(pin)
                    },
                    enabled = pin.length == 6
                ) { Text("Change") }
            },
            dismissButton = { TextButton(onClick = { changingPin = false }) { Text("Cancel") } }
        )
    }
    if (forgetting) {
        ConfirmDialog(
            title = "Forget this device?",
            message = "The saved PIN is removed from this phone and the device disconnects. You will need the PIN to pair again.",
            confirmLabel = "Forget",
            destructive = true,
            onConfirm = {
                forgetting = false
                vm.forget(connection.address)
            },
            onDismiss = { forgetting = false }
        )
    }
}

@Composable
private fun PinSection(reason: String, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    SectionCard(title = "Enter PIN") {
        Text(reason, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = { pin = it.filter(Char::isDigit).take(6) },
            singleLine = true,
            label = { Text("6-digit PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSubmit(pin) }, enabled = pin.length == 6) { Text("Connect") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun ScanSection(
    state: DeviceUiState,
    onScan: () -> Unit,
    onStop: () -> Unit,
    onConnect: (DiscoveredDevice) -> Unit,
    onEnableBluetooth: () -> Unit,
    onRequestPermission: () -> Unit,
    onDismissError: () -> Unit
) {
    val scan = state.scan
    scan.error?.let { error ->
        when (error) {
            is DuckyException.BluetoothDisabled -> ErrorBanner(error.message.orEmpty(), actionLabel = "Turn on", onAction = onEnableBluetooth, onDismiss = onDismissError)
            is DuckyException.PermissionDenied -> ErrorBanner(error.message.orEmpty(), actionLabel = "Grant", onAction = onRequestPermission, onDismiss = onDismissError)
            else -> ErrorBanner(error.message.orEmpty(), onDismiss = onDismissError)
        }
    }
    SectionCard(title = "Nearby devices") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (scan.scanning) {
                Button(onClick = onStop) { Text("Stop scanning") }
            } else {
                Button(onClick = onScan) {
                    Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Scan")
                }
            }
        }
        if (scan.scanning) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        if (scan.devices.isEmpty()) {
            if (!scan.scanning) {
                EmptyState(
                    icon = Icons.Filled.Bluetooth,
                    title = "No devices found",
                    message = "Power the ESP32-S3, keep it close, and scan. The device advertises for a limited time after boot or after pressing its button."
                )
            } else {
                Text("Looking for DuckyESP devices…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            scan.devices.forEach { device ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onConnect(device) }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(device.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(device.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SignalBars(device.signalLevel)
                }
            }
        }
    }
}
