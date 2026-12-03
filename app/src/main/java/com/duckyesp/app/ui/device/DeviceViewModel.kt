package com.duckyesp.app.ui.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckyesp.app.data.ConnectionState
import com.duckyesp.app.data.DeviceRepository
import com.duckyesp.app.data.FirmwareUpdateRepository
import com.duckyesp.app.data.ScanState
import com.duckyesp.app.data.prefs.AppSettings
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.firmware.FirmwareUpdateState
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.protocol.ConfigUpdate
import com.duckyesp.app.domain.protocol.DeviceInfo
import com.duckyesp.app.domain.protocol.DeviceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeviceUiState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    val scan: ScanState = ScanState(),
    val info: DeviceInfo? = null,
    val status: DeviceStatus = DeviceStatus.Empty,
    val settings: AppSettings = AppSettings(),
    val busy: Boolean = false,
    val message: String? = null,
    val bluetoothEnabled: Boolean = true,
    val firmware: FirmwareUpdateState = FirmwareUpdateState()
)

private data class Local(val busy: Boolean = false, val message: String? = null)

class DeviceViewModel(
    private val device: DeviceRepository,
    private val settings: SettingsRepository,
    private val firmwareUpdates: FirmwareUpdateRepository
) : ViewModel() {

    private val local = MutableStateFlow(Local())

    val state: StateFlow<DeviceUiState> = combine(
        device.connection,
        device.scan,
        device.info,
        device.status,
        settings.settings,
        local,
        firmwareUpdates.state
    ) { values ->
        DeviceUiState(
            connection = values[0] as ConnectionState,
            scan = values[1] as ScanState,
            info = values[2] as DeviceInfo?,
            status = values[3] as DeviceStatus,
            settings = values[4] as AppSettings,
            busy = (values[5] as Local).busy,
            message = (values[5] as Local).message,
            bluetoothEnabled = device.isBluetoothEnabled(),
            firmware = values[6] as FirmwareUpdateState
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DeviceUiState())

    init {
        viewModelScope.launch {
            device.events.collect { e -> local.update { it.copy(message = e.message) } }
        }
    }

    fun startScan() = device.startScan()

    fun stopScan() = device.stopScan()

    fun clearScanError() = device.clearScanError()

    fun connect(address: String, pin: String? = null) = device.connect(address, pin)

    fun reconnect() = device.reconnect()

    fun disconnect() = device.disconnect()

    fun forget(address: String) = device.forgetDevice(address)

    fun dismissMessage() = local.update { it.copy(message = null) }

    fun checkFirmware() = firmwareUpdates.check(force = true)

    fun dismissFirmware(version: String) = firmwareUpdates.dismiss(version)

    fun clearFirmwareError() = firmwareUpdates.clearError()

    private fun configure(success: String, update: ConfigUpdate) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            try {
                device.updateDeviceConfig(update)
                local.value = Local(message = success)
            } catch (e: DuckyException) {
                local.value = Local(message = e.message)
            }
        }
    }

    fun rename(name: String) = configure("Device renamed", ConfigUpdate(name = name.trim()))

    fun setLayout(layout: KeyboardLayout) = configure("Device layout set to ${layout.label}", ConfigUpdate(layout = layout))

    fun setTypingDelay(ms: Int) = configure("Typing delay updated", ConfigUpdate(typingDelayMs = ms))

    fun changePin(newPin: String) {
        if (local.value.busy) return
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            try {
                device.changePin(newPin)
                local.value = Local(message = "PIN changed")
            } catch (e: DuckyException) {
                local.value = Local(message = e.message)
            }
        }
    }
}
