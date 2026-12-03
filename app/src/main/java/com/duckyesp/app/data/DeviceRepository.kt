package com.duckyesp.app.data

import android.content.Context
import android.os.SystemClock
import com.duckyesp.app.data.ble.BlePermissions
import com.duckyesp.app.data.ble.BleScanner
import com.duckyesp.app.data.ble.DeviceSession
import com.duckyesp.app.data.ble.DiscoveredDevice
import com.duckyesp.app.data.ble.GattConnection
import com.duckyesp.app.data.prefs.LastExecution
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.exec.ExecState
import com.duckyesp.app.domain.model.Script
import com.duckyesp.app.domain.protocol.BleHost
import com.duckyesp.app.domain.protocol.ConfigUpdate
import com.duckyesp.app.domain.protocol.CredentialStore
import com.duckyesp.app.domain.protocol.DeviceDefaults
import com.duckyesp.app.domain.protocol.DeviceInfo
import com.duckyesp.app.domain.protocol.DeviceStatus
import com.duckyesp.app.domain.protocol.OutputMode
import com.duckyesp.app.domain.script.ScriptParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val address: String, val stage: String) : ConnectionState
    data class NeedsPin(val address: String, val reason: String) : ConnectionState
    data class Connected(val address: String, val name: String) : ConnectionState
    data class Failed(val address: String?, val error: DuckyException) : ConnectionState
}

data class ScanState(
    val scanning: Boolean = false,
    val devices: List<DiscoveredDevice> = emptyList(),
    val error: DuckyException? = null
)

class DeviceRepository(
    private val context: Context,
    private val scanner: BleScanner,
    private val credentials: CredentialStore,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope
) {
    private val connectionFlow = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    private val scanFlow = MutableStateFlow(ScanState())
    private val infoFlow = MutableStateFlow<DeviceInfo?>(null)
    private val statusFlow = MutableStateFlow(DeviceStatus.Empty)
    private val hostsFlow = MutableStateFlow<List<BleHost>>(emptyList())
    private val eventFlow = MutableSharedFlow<DuckyException>(extraBufferCapacity = 16)

    val connection: StateFlow<ConnectionState> = connectionFlow.asStateFlow()
    val scan: StateFlow<ScanState> = scanFlow.asStateFlow()
    val info: StateFlow<DeviceInfo?> = infoFlow.asStateFlow()
    val status: StateFlow<DeviceStatus> = statusFlow.asStateFlow()
    val hosts: StateFlow<List<BleHost>> = hostsFlow.asStateFlow()
    val events: SharedFlow<DuckyException> = eventFlow

    private var link: GattConnection? = null
    private var session: DeviceSession? = null
    private var scanJob: Job? = null
    private var connectJob: Job? = null
    private var reconnectJob: Job? = null
    private var watchJobs: List<Job> = emptyList()
    private var userDisconnected = false
    private var currentScriptName: String = ""

    fun isBluetoothEnabled(): Boolean = scanner.isEnabled()

    fun isBluetoothSupported(): Boolean = scanner.isSupported()

    fun startScan() {
        if (scanFlow.value.scanning) return
        if (!scanner.isSupported()) {
            scanFlow.value = ScanState(error = DuckyException.BluetoothUnavailable())
            return
        }
        if (!BlePermissions.hasAll(context)) {
            scanFlow.value = ScanState(error = DuckyException.PermissionDenied())
            return
        }
        if (!scanner.isEnabled()) {
            scanFlow.value = ScanState(error = DuckyException.BluetoothDisabled())
            return
        }
        scanFlow.value = ScanState(scanning = true)
        scanJob = scope.launch {
            try {
                withTimeoutOrNull(SCAN_DURATION_MS) {
                    scanner.scan().collect { found ->
                        scanFlow.update { it.copy(devices = merge(it.devices, found)) }
                    }
                }
            } catch (e: DuckyException) {
                scanFlow.update { it.copy(error = e) }
            } finally {
                scanFlow.update { it.copy(scanning = false) }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        scanFlow.update { it.copy(scanning = false) }
    }

    fun clearScanError() {
        scanFlow.update { it.copy(error = null) }
    }

    private fun merge(current: List<DiscoveredDevice>, found: DiscoveredDevice): List<DiscoveredDevice> {
        val now = SystemClock.elapsedRealtime()
        val updated = current.filter { it.address != found.address && now - it.lastSeenMs < STALE_MS } + found
        return updated.sortedByDescending { it.rssi }
    }

    fun connect(address: String, pin: String? = null) {
        connectJob?.cancel()
        reconnectJob?.cancel()
        connectJob = scope.launch { connectInternal(address, pin) }
    }

    fun reconnect() {
        scope.launch {
            val address = (connectionFlow.value as? ConnectionState.Failed)?.address
                ?: (connectionFlow.value as? ConnectionState.NeedsPin)?.address
                ?: settings.settings.first().lastDeviceAddress
            if (address == null) {
                eventFlow.tryEmit(DuckyException.GattOperation("no previously connected device"))
            } else {
                connect(address)
            }
        }
    }

    fun disconnect() {
        userDisconnected = true
        reconnectJob?.cancel()
        connectJob?.cancel()
        teardown()
        connectionFlow.value = ConnectionState.Disconnected
    }

    fun forgetDevice(address: String) {
        scope.launch {
            credentials.clear(address)
            if (settings.settings.first().lastDeviceAddress == address) settings.setLastDevice(null)
        }
        val state = connectionFlow.value
        if ((state as? ConnectionState.Connected)?.address == address) disconnect()
    }

    private fun teardown() {
        watchJobs.forEach { it.cancel() }
        watchJobs = emptyList()
        session?.close()
        link?.close()
        session = null
        link = null
        infoFlow.value = null
        statusFlow.value = DeviceStatus.Empty
        hostsFlow.value = emptyList()
    }

    private suspend fun connectInternal(address: String, pin: String?) {
        userDisconnected = false
        teardown()
        stopScan()
        connectionFlow.value = ConnectionState.Connecting(address, "Connecting")
        try {
            if (!scanner.isSupported()) throw DuckyException.BluetoothUnavailable()
            if (!scanner.isEnabled()) throw DuckyException.BluetoothDisabled()
            if (!BlePermissions.hasAll(context)) throw DuckyException.PermissionDenied()
            val newLink = GattConnection(context, scanner.remoteDevice(address))
            link = newLink
            newLink.open()
            connectionFlow.value = ConnectionState.Connecting(address, "Authenticating")
            val newSession = DeviceSession(newLink, credentials, address, scope)
            session = newSession
            newSession.authenticate(pin)
            connectionFlow.value = ConnectionState.Connecting(address, "Reading device information")
            val deviceInfo = newSession.getInfo()
            newSession.getStatus()
            infoFlow.value = deviceInfo
            settings.setLastDevice(address)
            connectionFlow.value = ConnectionState.Connected(address, deviceInfo.name)
            startWatchers(newLink, newSession, address)
            syncExecutionSettings(deviceInfo, newSession)
        } catch (e: CancellationException) {
            teardown()
            throw e
        } catch (e: DuckyException) {
            teardown()
            connectionFlow.value = when (e) {
                is DuckyException.PinRequired -> ConnectionState.NeedsPin(address, e.reason)
                is DuckyException.AuthenticationFailed -> ConnectionState.NeedsPin(address, e.message ?: "Wrong PIN.")
                is DuckyException.LockedOut -> ConnectionState.NeedsPin(address, e.message ?: "Locked out.")
                else -> ConnectionState.Failed(address, e)
            }
        }
    }

    private fun startWatchers(l: GattConnection, s: DeviceSession, address: String) {
        watchJobs = listOf(
            scope.launch {
                l.connected.first { !it }
                onLinkLost(address)
            },
            scope.launch {
                var previous = ExecState.IDLE
                s.status.filterNotNull().collect { st ->
                    statusFlow.value = st
                    if (previous.isActive && st.state.isTerminal) {
                        val name = currentScriptName.ifBlank { "Script" }
                        scope.launch {
                            settings.recordExecution(LastExecution(System.currentTimeMillis(), name, outcomeLabel(st)))
                        }
                    }
                    previous = st.state
                }
            },
            scope.launch {
                s.protocolProblems.collect { eventFlow.tryEmit(it) }
            },
            scope.launch {
                while (true) {
                    val reachable = try {
                        s.getStatus()
                        true
                    } catch (e: DuckyException) {
                        false
                    }
                    if (reachable) pollHosts(s)
                    delay(HOST_POLL_MS)
                }
            }
        )
    }

    private suspend fun pollHosts(s: DeviceSession) {
        if (infoFlow.value?.outputMode != OutputMode.BLE) {
            hostsFlow.value = emptyList()
            return
        }
        try {
            hostsFlow.value = s.getHosts().hosts
        } catch (e: DuckyException) {
            return
        }
    }

    private fun outcomeLabel(st: DeviceStatus): String = when (st.state) {
        ExecState.COMPLETED -> "Completed"
        ExecState.STOPPED -> "Stopped"
        ExecState.ABORTED -> "Aborted"
        ExecState.ERROR -> "Failed (device error ${st.errorCode})"
        else -> "Finished"
    }

    private fun onLinkLost(address: String) {
        val lost = DuckyException.Disconnected(link?.disconnectStatus)
        teardown()
        connectionFlow.value = ConnectionState.Failed(address, lost)
        eventFlow.tryEmit(lost)
        if (!userDisconnected) scheduleReconnect(address)
    }

    private fun scheduleReconnect(address: String) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            if (!settings.settings.first().autoReconnect) return@launch
            for (attempt in 1..MAX_RECONNECT_ATTEMPTS) {
                delay(RECONNECT_DELAY_MS * attempt)
                if (userDisconnected) return@launch
                connectInternal(address, null)
                if (connectionFlow.value is ConnectionState.Connected) return@launch
                if (connectionFlow.value is ConnectionState.NeedsPin) return@launch
            }
        }
    }

    private suspend fun syncExecutionSettings(deviceInfo: DeviceInfo, s: DeviceSession) {
        val wanted = settings.settings.first()
        val update = ConfigUpdate(
            startDelayMs = wanted.startDelayMs.takeIf { it != deviceInfo.startDelayMs },
            abortOnError = wanted.abortOnError.takeIf { it != deviceInfo.abortOnError },
            stopOnDisconnect = wanted.stopOnDisconnect.takeIf { it != deviceInfo.stopOnDisconnect },
            outputMode = wanted.outputMode.takeIf { it != deviceInfo.outputMode },
            bleName = wanted.bleName.takeIf { it != deviceInfo.bleName }
        )
        val nothing = update.startDelayMs == null && update.abortOnError == null && update.stopOnDisconnect == null &&
            update.outputMode == null && update.bleName == null
        if (nothing) return
        try {
            infoFlow.value = s.setConfig(update)
        } catch (e: DuckyException) {
            eventFlow.tryEmit(e)
        }
    }

    private fun requireSession(): DeviceSession = session ?: throw DuckyException.NotConnected()

    suspend fun prepareScript(script: Script, onProgress: (Float) -> Unit) {
        val s = requireSession()
        val parsed = ScriptParser.parse(script.content, script.layout)
        if (!parsed.isValid) throw DuckyException.InvalidScript(parsed.issues)
        currentScriptName = script.name
        s.uploadScript(script.content, script.layout, script.typingDelayMs, onProgress)
        s.getStatus()
    }

    suspend fun cancelTransfer() {
        requireSession().cancelTransfer()
    }

    suspend fun startExecution() = requireSession().start()

    suspend fun pauseExecution() = requireSession().pause()

    suspend fun resumeExecution() = requireSession().resume()

    suspend fun stopExecution() = requireSession().stop()

    suspend fun abortExecution() = requireSession().abort()

    suspend fun refreshInfo(): DeviceInfo = requireSession().getInfo().also { infoFlow.value = it }

    suspend fun updateDeviceConfig(update: ConfigUpdate): DeviceInfo =
        requireSession().setConfig(update).also { infoFlow.value = it }

    suspend fun setOutputMode(mode: OutputMode) {
        settings.setOutputMode(mode)
        if (session != null) {
            updateDeviceConfig(ConfigUpdate(outputMode = mode))
            pollHosts(requireSession())
        }
    }

    suspend fun setBleName(name: String) {
        val trimmed = name.trim()
        if (!DeviceDefaults.isValidName(trimmed)) throw DuckyException.InvalidName()
        settings.setBleName(trimmed)
        if (session != null) updateDeviceConfig(ConfigUpdate(bleName = trimmed))
    }

    suspend fun kickHost(address: String) {
        val s = requireSession()
        s.kickHost(address)
        pollHosts(s)
    }

    suspend fun kickAllHosts() {
        val s = requireSession()
        s.kickAll()
        pollHosts(s)
    }

    suspend fun changePin(newPin: String) = requireSession().changePin(newPin)

    private companion object {
        const val SCAN_DURATION_MS = 20000L
        const val STALE_MS = 20000L
        const val MAX_RECONNECT_ATTEMPTS = 3
        const val RECONNECT_DELAY_MS = 2000L
        const val HOST_POLL_MS = 3000L
    }
}
