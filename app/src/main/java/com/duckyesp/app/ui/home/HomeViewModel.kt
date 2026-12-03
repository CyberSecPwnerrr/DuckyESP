package com.duckyesp.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckyesp.app.data.ConnectionState
import com.duckyesp.app.data.DeviceRepository
import com.duckyesp.app.data.FirmwareUpdateRepository
import com.duckyesp.app.data.ScriptRepository
import com.duckyesp.app.data.prefs.AppSettings
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.data.prefs.TargetDevice
import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.exec.ExecutionControls
import com.duckyesp.app.domain.firmware.FirmwareUpdateState
import com.duckyesp.app.domain.firmware.FirmwareVersion
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.protocol.BleHost
import com.duckyesp.app.domain.protocol.DeviceInfo
import com.duckyesp.app.domain.protocol.DeviceStatus
import com.duckyesp.app.domain.protocol.OutputMode
import com.duckyesp.app.domain.script.CompatibilityReport
import com.duckyesp.app.domain.script.DeviceCapabilities
import com.duckyesp.app.domain.script.ParsedScript
import com.duckyesp.app.domain.script.ScriptCompatibility
import com.duckyesp.app.domain.script.ScriptParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RunPhase { IDLE, TRANSFERRING, ANIMATING, STARTING }

data class HomeUiState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    val deviceName: String = "DuckyESP",
    val info: DeviceInfo? = null,
    val status: DeviceStatus = DeviceStatus.Empty,
    val scripts: List<Script> = emptyList(),
    val selected: Script? = null,
    val parsed: ParsedScript? = null,
    val settings: AppSettings = AppSettings(),
    val phase: RunPhase = RunPhase.IDLE,
    val transferProgress: Float = 0f,
    val controls: ExecutionControls = ExecutionControls(false, false, false, false, false),
    val busy: Boolean = false,
    val message: String? = null,
    val mode: OutputMode = OutputMode.USB,
    val bleName: String = "",
    val hosts: List<BleHost> = emptyList(),
    val compatibility: CompatibilityReport = CompatibilityReport.Empty,
    val firmware: FirmwareUpdateState = FirmwareUpdateState()
) {
    val connected: Boolean get() = connection is ConnectionState.Connected
    val running: Boolean get() = status.state.isActive
    val canStart: Boolean
        get() = connected && selected != null && parsed?.isValid == true && !compatibility.blocked && phase == RunPhase.IDLE &&
            !status.state.isActive && status.usbReady
    val expectedDurationMs: Long?
        get() = parsed?.takeIf { it.isValid }?.let {
            ScriptParser.estimateDurationMs(it, selected?.typingDelayMs ?: 0, settings.startDelayMs)
        }
}

private data class Transient(
    val phase: RunPhase = RunPhase.IDLE,
    val progress: Float = 0f,
    val busy: Boolean = false,
    val message: String? = null
)

class HomeViewModel(
    private val device: DeviceRepository,
    private val scripts: ScriptRepository,
    private val settings: SettingsRepository,
    private val firmwareUpdates: FirmwareUpdateRepository
) : ViewModel() {

    private val transient = MutableStateFlow(Transient())
    private var runJob: Job? = null

    val state: StateFlow<HomeUiState> = combine(
        device.connection,
        device.info,
        device.status,
        scripts.observeAll(),
        settings.settings,
        transient,
        device.hosts,
        firmwareUpdates.state
    ) { values ->
        val connection = values[0] as ConnectionState
        val info = values[1] as DeviceInfo?
        val status = values[2] as DeviceStatus
        @Suppress("UNCHECKED_CAST")
        val list = values[3] as List<Script>
        val prefs = values[4] as AppSettings
        val t = values[5] as Transient
        @Suppress("UNCHECKED_CAST")
        val hostList = values[6] as List<BleHost>
        val firmware = values[7] as FirmwareUpdateState
        val selected = list.firstOrNull { it.id == prefs.selectedScriptId } ?: list.maxByOrNull { it.updatedAt }
        val parsed = selected?.let { ScriptParser.parse(it.content, it.layout) }
        val connected = connection is ConnectionState.Connected
        val compatibility = if (selected != null && parsed != null) {
            ScriptCompatibility.check(
                parsed = parsed,
                byteCount = selected.byteCount,
                device = info?.takeIf { connected }?.let {
                    DeviceCapabilities(FirmwareVersion(it.firmwareMajor, it.firmwareMinor, it.firmwarePatch), it.maxScriptBytes)
                },
                phoneTarget = prefs.targetDevice == TargetDevice.PHONE
            )
        } else CompatibilityReport.Empty
        HomeUiState(
            connection = connection,
            deviceName = (connection as? ConnectionState.Connected)?.name?.takeIf { it.isNotBlank() } ?: info?.name ?: "DuckyESP",
            info = info,
            status = status,
            scripts = list,
            selected = selected,
            parsed = parsed,
            settings = prefs,
            phase = t.phase,
            transferProgress = t.progress,
            controls = ExecutionControls.forState(status.state, connected, selected != null),
            busy = t.busy,
            message = t.message,
            mode = info?.outputMode ?: prefs.outputMode,
            bleName = info?.bleName ?: prefs.bleName,
            hosts = hostList,
            compatibility = compatibility,
            firmware = firmware
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    fun selectScript(id: Long) {
        viewModelScope.launch { settings.setSelectedScript(id) }
    }

    fun setLayout(layout: KeyboardLayout) {
        val script = state.value.selected ?: return
        viewModelScope.launch { scripts.setLayout(script.id, layout) }
    }

    fun setTarget(target: TargetDevice) {
        viewModelScope.launch { settings.setTargetDevice(target) }
    }

    fun dismissMessage() {
        transient.update { it.copy(message = null) }
    }

    fun startRun() {
        val current = state.value
        val script = current.selected ?: return
        if (runJob?.isActive == true || !current.canStart) return
        val animate = current.settings.playStartAnimation && current.mode == OutputMode.USB
        runJob = viewModelScope.launch {
            transient.value = Transient(phase = RunPhase.TRANSFERRING)
            try {
                device.prepareScript(script) { p -> transient.update { it.copy(progress = p) } }
                if (animate) {
                    transient.update { it.copy(phase = RunPhase.ANIMATING, progress = 1f) }
                    delay(PlugInTiming.DURATION_MS.toLong())
                }
                transient.update { it.copy(phase = RunPhase.STARTING) }
                device.startExecution()
                transient.value = Transient()
            } catch (e: CancellationException) {
                transient.value = Transient()
                throw e
            } catch (e: DuckyException) {
                transient.value = Transient(message = e.message)
            }
        }
    }

    fun cancelRun() {
        val job = runJob
        val phase = state.value.phase
        job?.cancel()
        runJob = null
        transient.value = Transient()
        if (phase == RunPhase.TRANSFERRING) {
            viewModelScope.launch { runCatching { device.cancelTransfer() } }
        }
    }

    private fun control(action: suspend () -> Unit) {
        if (state.value.busy) return
        viewModelScope.launch {
            transient.update { it.copy(busy = true) }
            try {
                action()
                transient.update { it.copy(busy = false) }
            } catch (e: DuckyException) {
                transient.update { it.copy(busy = false, message = e.message) }
            }
        }
    }

    fun pause() = control { device.pauseExecution() }

    fun resume() = control { device.resumeExecution() }

    fun stop() = control { device.stopExecution() }

    fun abort() = control { device.abortExecution() }

    fun setMode(mode: OutputMode) = control { device.setOutputMode(mode) }

    fun setBleName(name: String) = control { device.setBleName(name) }

    fun kickHost(address: String) = control { device.kickHost(address) }

    fun kickAllHosts() = control { device.kickAllHosts() }

    fun reconnect() = device.reconnect()

    fun dismissFirmware(version: String) = firmwareUpdates.dismiss(version)
}
