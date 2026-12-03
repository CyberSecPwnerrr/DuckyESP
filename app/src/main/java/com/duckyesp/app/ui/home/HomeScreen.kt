package com.duckyesp.app.ui.home

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duckyesp.app.data.ConnectionState
import com.duckyesp.app.data.prefs.TargetDevice
import com.duckyesp.app.domain.exec.ExecState
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.protocol.OutputMode
import com.duckyesp.app.domain.script.CompatibilityFinding
import com.duckyesp.app.domain.script.Severity
import com.duckyesp.app.ui.LocalViewModelFactory
import com.duckyesp.app.ui.components.ConfirmDialog
import com.duckyesp.app.ui.components.Format
import com.duckyesp.app.ui.components.InfoRow
import com.duckyesp.app.ui.components.SectionCard
import com.duckyesp.app.ui.components.StatusPill
import com.duckyesp.app.ui.components.UpdateBanner
import com.duckyesp.app.ui.theme.MonoFamily

@Composable
fun HomeScreen(
    onOpenDevice: () -> Unit,
    onOpenScripts: () -> Unit,
    onEditScript: (Long) -> Unit
) {
    val vm: HomeViewModel = viewModel(factory = LocalViewModelFactory.current)
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmStart by remember { mutableStateOf(false) }
    var confirmAbort by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.dismissMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("DuckyESP", style = MaterialTheme.typography.headlineLarge)
                val uriHandler = LocalUriHandler.current
                state.firmware.available?.takeIf { state.firmware.showBanner }?.let { release ->
                    UpdateBanner(
                        title = "Firmware ${release.version} is available",
                        message = "This device runs ${state.firmware.installed ?: "an unknown version"}.",
                        actionLabel = "View release",
                        onAction = { runCatching { uriHandler.openUri(release.url) } },
                        onDismiss = { vm.dismissFirmware(release.version.toString()) }
                    )
                }
                ConnectionCard(state, onOpenDevice, vm::reconnect)
                OutputSection(
                    state = state,
                    onMode = vm::setMode,
                    onBleName = vm::setBleName,
                    onKick = vm::kickHost,
                    onKickAll = vm::kickAllHosts
                )
                ScriptCard(
                    state = state,
                    onSelect = vm::selectScript,
                    onLayout = vm::setLayout,
                    onTarget = vm::setTarget,
                    onEdit = onEditScript,
                    onOpenScripts = onOpenScripts
                )
                RunCard(
                    state = state,
                    onStart = { if (state.settings.confirmBeforeStart) confirmStart = true else vm.startRun() },
                    onCancel = vm::cancelRun,
                    onPause = vm::pause,
                    onResume = vm::resume,
                    onStop = vm::stop,
                    onAbort = { confirmAbort = true }
                )
                state.settings.lastExecution?.let { last ->
                    SectionCard(title = "Last run") {
                        InfoRow("Script", last.scriptName)
                        InfoRow("Result", last.outcome)
                        InfoRow("When", Format.relative(last.timestamp))
                    }
                }
            }
            if (state.phase == RunPhase.ANIMATING) {
                PlugInOverlay(scriptName = state.selected?.name ?: "", target = state.settings.targetDevice)
            }
        }
    }

    if (confirmStart) {
        ConfirmDialog(
            title = "Run script?",
            message = "\"${state.selected?.name.orEmpty()}\" will type on ${if (state.mode == OutputMode.BLE) "the ${state.settings.targetDevice.noun} connected over Bluetooth" else "the ${state.settings.targetDevice.noun} the ${state.deviceName} is plugged into"}. Make sure that is the ${state.settings.targetDevice.noun} you intend to automate.",
            confirmLabel = "Run",
            onConfirm = {
                confirmStart = false
                vm.startRun()
            },
            onDismiss = { confirmStart = false }
        )
    }
    if (confirmAbort) {
        ConfirmDialog(
            title = "Abort immediately?",
            message = "All keys are released at once and the script ends.",
            confirmLabel = "Abort",
            destructive = true,
            onConfirm = {
                confirmAbort = false
                vm.abort()
            },
            onDismiss = { confirmAbort = false }
        )
    }
}

@Composable
private fun ConnectionCard(state: HomeUiState, onOpenDevice: () -> Unit, onReconnect: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(
                if (state.connected) Icons.Filled.BluetoothConnected else Icons.Filled.BluetoothDisabled,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = if (state.connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (state.connected) state.deviceName else "No device",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    connectionLine(state),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (state.connected) {
            val info = state.info
            Spacer(Modifier.height(12.dp))
            if (info != null) {
                InfoRow("Firmware", info.firmwareVersion)
                InfoRow(
                    "Computer",
                    when {
                        state.mode == OutputMode.BLE && state.status.usbReady -> "Bluetooth keyboard connected"
                        state.mode == OutputMode.BLE -> "Waiting for a Bluetooth connection"
                        state.status.usbReady -> "USB keyboard ready"
                        else -> "Waiting for USB host"
                    }
                )
            }
        } else {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenDevice) { Text("Connect") }
                if (state.connection is ConnectionState.Failed) {
                    OutlinedButton(onClick = onReconnect) { Text("Reconnect") }
                }
            }
        }
    }
}

private fun connectionLine(state: HomeUiState): String = when (val c = state.connection) {
    is ConnectionState.Connected -> "Connected over Bluetooth"
    is ConnectionState.Connecting -> c.stage + "…"
    is ConnectionState.NeedsPin -> "PIN required"
    is ConnectionState.Failed -> c.error.message ?: "Connection failed"
    ConnectionState.Disconnected -> "Not connected"
}

@Composable
private fun ScriptCard(
    state: HomeUiState,
    onSelect: (Long) -> Unit,
    onLayout: (KeyboardLayout) -> Unit,
    onTarget: (TargetDevice) -> Unit,
    onEdit: (Long) -> Unit,
    onOpenScripts: () -> Unit
) {
    val script = state.selected
    var menu by remember { mutableStateOf(false) }
    SectionCard(title = "Script") {
        if (script == null) {
            Text(
                "No scripts yet. Create or import one to get started.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = onOpenScripts) { Text("Open scripts") }
            return@SectionCard
        }
        Box {
            TextButton(onClick = { menu = true }) {
                Text(script.name, style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose script")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                state.scripts.sortedWith(compareByDescending<com.duckyesp.app.domain.model.Script> { it.favorite }.thenBy { it.name.lowercase() }).forEach { item ->
                    DropdownMenuItem(
                        text = { Text(if (item.favorite) "★ ${item.name}" else item.name) },
                        onClick = {
                            menu = false
                            onSelect(item.id)
                        }
                    )
                }
            }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeyboardLayout.entries.forEach { layout ->
                FilterChip(
                    selected = script.layout == layout,
                    onClick = { onLayout(layout) },
                    enabled = !state.running && state.phase == RunPhase.IDLE,
                    label = { Text(layout.displayName) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Target device", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TargetDevice.entries.forEach { target ->
                FilterChip(
                    selected = state.settings.targetDevice == target,
                    onClick = { onTarget(target) },
                    enabled = !state.running && state.phase == RunPhase.IDLE,
                    label = { Text(target.label) }
                )
            }
        }
        if (state.settings.targetDevice == TargetDevice.PHONE) {
            Text(
                "Scripts written for Windows still run on a phone, but shortcuts like GUI r, ALT TAB or CTRL ALT DELETE have no matching controls there, so they will not behave the way they do on a PC. Writing scripts for the target's own controls is part of the lesson.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        InfoRow("Lines", "${script.lineCount}")
        InfoRow("Size", Format.bytes(script.byteCount))
        state.expectedDurationMs?.let { InfoRow("Estimated time", Format.elapsed(it)) }
        val parsed = state.parsed
        if (parsed != null && !parsed.isValid) {
            val first = parsed.issues.first()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text(
                    "${parsed.issues.size} problem(s). Line ${first.line}: ${first.message}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        state.compatibility.findings.forEach { CompatibilityRow(it) }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { onEdit(script.id) }) {
            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Edit script")
        }
    }
}

@Composable
private fun CompatibilityRow(finding: CompatibilityFinding) {
    val color = when (finding.severity) {
        Severity.BLOCKER -> MaterialTheme.colorScheme.error
        Severity.WARNING -> MaterialTheme.colorScheme.tertiary
        Severity.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Column {
            Text(
                finding.line?.let { "${finding.title} (line $it)" } ?: finding.title,
                style = MaterialTheme.typography.labelLarge,
                color = color
            )
            Text(finding.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RunCard(
    state: HomeUiState,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onAbort: () -> Unit
) {
    val status = state.status
    SectionCard(title = "Run") {
        when {
            state.phase == RunPhase.TRANSFERRING -> {
                Text("Sending script to ${state.deviceName}…", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { state.transferProgress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onCancel) { Text("Cancel") }
            }
            state.phase == RunPhase.ANIMATING || state.phase == RunPhase.STARTING -> {
                Text("Starting…", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onCancel) { Text("Cancel") }
            }
            status.state.isActive -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatusPill(
                        if (status.state == ExecState.PAUSED) "Paused" else "Running",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Line ${status.line} of ${status.totalLines}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                if (status.command.isNotBlank()) {
                    Text(
                        status.command,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                InfoRow("Elapsed", Format.elapsed(status.elapsedMs))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    if (state.controls.canResume) {
                        Button(onClick = onResume, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Resume")
                        }
                    } else {
                        FilledTonalButton(onClick = onPause, enabled = state.controls.canPause && !state.busy, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Pause, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Pause")
                        }
                    }
                    OutlinedButton(onClick = onStop, enabled = state.controls.canStop && !state.busy, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Stop, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Stop")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onAbort,
                    enabled = state.controls.canAbort,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Abort now") }
            }
            else -> {
                if (status.state.isTerminal) {
                    Text(terminalText(status.state, status.errorCode), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                }
                Button(onClick = onStart, enabled = state.canStart, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Start")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    startHint(state),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun terminalText(state: ExecState, errorCode: Int): String = when (state) {
    ExecState.COMPLETED -> "Script completed."
    ExecState.STOPPED -> "Script stopped."
    ExecState.ABORTED -> "Script aborted."
    ExecState.ERROR -> "Script failed (device error $errorCode)."
    else -> ""
}

private fun startHint(state: HomeUiState): String = when {
    !state.connected -> "Connect to a DuckyESP first."
    state.selected == null -> "Select or create a script."
    state.parsed?.isValid != true -> "Fix the script problems before starting."
    !state.status.usbReady && state.mode == OutputMode.BLE -> "Pair the target ${state.settings.targetDevice.noun} with \"${state.bleName}\" in its Bluetooth settings."
    !state.status.usbReady -> "Plug the ${state.deviceName} USB port into the target ${state.settings.targetDevice.noun}."
    else -> "The script is sent to the device, then typed on the ${state.settings.targetDevice.noun}."
}
