package com.duckyesp.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckyesp.app.data.ConnectionState
import com.duckyesp.app.data.DeviceRepository
import com.duckyesp.app.data.prefs.AppPalette
import com.duckyesp.app.data.prefs.AppSettings
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.data.prefs.ThemeMode
import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.protocol.ConfigUpdate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val connected: Boolean = false,
    val message: String? = null
)

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val device: DeviceRepository
) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<SettingsUiState> = combine(settings.settings, device.connection, message) { s, c, m ->
        SettingsUiState(s, c is ConnectionState.Connected, m)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun dismissMessage() {
        message.value = null
    }

    fun setThemeMode(mode: ThemeMode) = launch { settings.setThemeMode(mode) }

    fun setDynamicColor(enabled: Boolean) = launch { settings.setDynamicColor(enabled) }

    fun setPalette(palette: AppPalette) = launch { settings.setPalette(palette) }

    fun setAmoled(enabled: Boolean) = launch { settings.setAmoled(enabled) }

    fun setDefaultLayout(layout: KeyboardLayout) = launch { settings.setDefaultLayout(layout) }

    fun setDefaultTypingDelay(ms: Int) = launch { settings.setDefaultTypingDelay(ms) }

    fun setAutoReconnect(enabled: Boolean) = launch { settings.setAutoReconnect(enabled) }

    fun setConfirmBeforeStart(enabled: Boolean) = launch { settings.setConfirmBeforeStart(enabled) }

    fun setPlayAnimation(enabled: Boolean) = launch { settings.setPlayStartAnimation(enabled) }

    fun setEditorFontSize(sp: Int) = launch { settings.setEditorFontSize(sp) }

    fun setEditorLineNumbers(enabled: Boolean) = launch { settings.setEditorLineNumbers(enabled) }

    fun setEditorHighlight(enabled: Boolean) = launch { settings.setEditorSyntaxHighlight(enabled) }

    fun setStartDelay(ms: Int) = launch {
        settings.setStartDelay(ms)
        push(ConfigUpdate(startDelayMs = ms.coerceIn(0, 30000)))
    }

    fun setAbortOnError(enabled: Boolean) = launch {
        settings.setAbortOnError(enabled)
        push(ConfigUpdate(abortOnError = enabled))
    }

    fun setStopOnDisconnect(enabled: Boolean) = launch {
        settings.setStopOnDisconnect(enabled)
        push(ConfigUpdate(stopOnDisconnect = enabled))
    }

    private suspend fun push(update: ConfigUpdate) {
        if (device.connection.value !is ConnectionState.Connected) return
        try {
            device.updateDeviceConfig(update)
        } catch (e: DuckyException) {
            message.value = "Saved on the phone, but the device did not accept it: ${e.message}"
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
