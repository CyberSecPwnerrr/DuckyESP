package com.duckyesp.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duckyesp.app.domain.firmware.FirmwareRelease
import com.duckyesp.app.domain.firmware.FirmwareVersion
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.protocol.DeviceDefaults
import com.duckyesp.app.domain.protocol.OutputMode
import com.duckyesp.app.domain.script.ScriptLimits
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class AppPalette(val label: String, val swatch: Long) {
    DUCK("Duck", 0xFFFFC53D),
    OCEAN("Ocean", 0xFF4FA8E8),
    FOREST("Forest", 0xFF5DBB6E),
    ROSE("Rose", 0xFFE8688A),
    VIOLET("Violet", 0xFF9B7BE8),
    GRAPHITE("Graphite", 0xFF9AA3AD)
}

enum class TargetDevice(val label: String, val noun: String) {
    COMPUTER("Computer", "computer"),
    PHONE("Phone", "phone")
}

data class LastExecution(val timestamp: Long, val scriptName: String, val outcome: String)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val defaultLayout: KeyboardLayout = KeyboardLayout.EN,
    val defaultTypingDelayMs: Int = ScriptLimits.DEFAULT_TYPING_DELAY_MS,
    val autoReconnect: Boolean = true,
    val lastDeviceAddress: String? = null,
    val selectedScriptId: Long? = null,
    val confirmBeforeStart: Boolean = true,
    val playStartAnimation: Boolean = true,
    val startDelayMs: Int = 1000,
    val abortOnError: Boolean = true,
    val stopOnDisconnect: Boolean = true,
    val editorFontSizeSp: Int = 14,
    val editorLineNumbers: Boolean = true,
    val editorSyntaxHighlight: Boolean = true,
    val outputMode: OutputMode = OutputMode.USB,
    val bleName: String = DeviceDefaults.BLE_NAME,
    val targetDevice: TargetDevice = TargetDevice.COMPUTER,
    val lastExecution: LastExecution? = null,
    val palette: AppPalette = AppPalette.DUCK,
    val amoled: Boolean = false,
    val latestFirmware: FirmwareRelease? = null,
    val firmwareCheckedAt: Long = 0L,
    val dismissedFirmware: String? = null
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "duckyesp_settings")

class SettingsRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val defaultLayout = stringPreferencesKey("default_layout")
        val defaultTypingDelay = intPreferencesKey("default_typing_delay")
        val autoReconnect = booleanPreferencesKey("auto_reconnect")
        val lastDevice = stringPreferencesKey("last_device")
        val selectedScript = longPreferencesKey("selected_script")
        val confirmBeforeStart = booleanPreferencesKey("confirm_before_start")
        val playAnimation = booleanPreferencesKey("play_animation")
        val startDelay = intPreferencesKey("start_delay")
        val abortOnError = booleanPreferencesKey("abort_on_error")
        val stopOnDisconnect = booleanPreferencesKey("stop_on_disconnect")
        val editorFont = intPreferencesKey("editor_font")
        val editorLineNumbers = booleanPreferencesKey("editor_line_numbers")
        val editorHighlight = booleanPreferencesKey("editor_highlight")
        val outputMode = stringPreferencesKey("output_mode")
        val bleName = stringPreferencesKey("ble_name")
        val targetDevice = stringPreferencesKey("target_device")
        val lastExecTime = longPreferencesKey("last_exec_time")
        val lastExecName = stringPreferencesKey("last_exec_name")
        val lastExecOutcome = stringPreferencesKey("last_exec_outcome")
        val palette = stringPreferencesKey("palette")
        val amoled = booleanPreferencesKey("amoled")
        val fwTag = stringPreferencesKey("fw_latest_tag")
        val fwName = stringPreferencesKey("fw_latest_name")
        val fwUrl = stringPreferencesKey("fw_latest_url")
        val fwChecked = longPreferencesKey("fw_checked_at")
        val fwDismissed = stringPreferencesKey("fw_dismissed")
    }

    val settings: Flow<AppSettings> = store.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { p ->
            val defaults = AppSettings()
            val execTime = p[Keys.lastExecTime]
            AppSettings(
                themeMode = p[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: defaults.themeMode,
                dynamicColor = p[Keys.dynamicColor] ?: defaults.dynamicColor,
                defaultLayout = p[Keys.defaultLayout]?.let { KeyboardLayout.fromName(it) } ?: defaults.defaultLayout,
                defaultTypingDelayMs = p[Keys.defaultTypingDelay] ?: defaults.defaultTypingDelayMs,
                autoReconnect = p[Keys.autoReconnect] ?: defaults.autoReconnect,
                lastDeviceAddress = p[Keys.lastDevice],
                selectedScriptId = p[Keys.selectedScript],
                confirmBeforeStart = p[Keys.confirmBeforeStart] ?: defaults.confirmBeforeStart,
                playStartAnimation = p[Keys.playAnimation] ?: defaults.playStartAnimation,
                startDelayMs = p[Keys.startDelay] ?: defaults.startDelayMs,
                abortOnError = p[Keys.abortOnError] ?: defaults.abortOnError,
                stopOnDisconnect = p[Keys.stopOnDisconnect] ?: defaults.stopOnDisconnect,
                editorFontSizeSp = p[Keys.editorFont] ?: defaults.editorFontSizeSp,
                editorLineNumbers = p[Keys.editorLineNumbers] ?: defaults.editorLineNumbers,
                editorSyntaxHighlight = p[Keys.editorHighlight] ?: defaults.editorSyntaxHighlight,
                outputMode = p[Keys.outputMode]?.let { runCatching { OutputMode.valueOf(it) }.getOrNull() } ?: defaults.outputMode,
                bleName = p[Keys.bleName]?.takeIf { DeviceDefaults.isValidName(it) } ?: defaults.bleName,
                targetDevice = p[Keys.targetDevice]?.let { runCatching { TargetDevice.valueOf(it) }.getOrNull() } ?: defaults.targetDevice,
                lastExecution = if (execTime != null) {
                    LastExecution(execTime, p[Keys.lastExecName] ?: "Script", p[Keys.lastExecOutcome] ?: "Finished")
                } else null,
                palette = p[Keys.palette]?.let { runCatching { AppPalette.valueOf(it) }.getOrNull() } ?: defaults.palette,
                amoled = p[Keys.amoled] ?: defaults.amoled,
                latestFirmware = p[Keys.fwTag]?.let { tag ->
                    val url = p[Keys.fwUrl]
                    val version = FirmwareVersion.parse(tag)
                    if (url != null && version != null) FirmwareRelease(version, tag, p[Keys.fwName] ?: tag, url) else null
                },
                firmwareCheckedAt = p[Keys.fwChecked] ?: 0L,
                dismissedFirmware = p[Keys.fwDismissed]
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) = store.edit { it[Keys.themeMode] = mode.name }

    suspend fun setPalette(palette: AppPalette) = store.edit { it[Keys.palette] = palette.name }

    suspend fun setAmoled(enabled: Boolean) = store.edit { it[Keys.amoled] = enabled }

    suspend fun recordFirmwareCheck(release: FirmwareRelease, checkedAt: Long) = store.edit {
        it[Keys.fwTag] = release.tag
        it[Keys.fwName] = release.name
        it[Keys.fwUrl] = release.url
        it[Keys.fwChecked] = checkedAt
    }

    suspend fun recordFirmwareCheckWithoutRelease(checkedAt: Long) = store.edit {
        it.remove(Keys.fwTag)
        it.remove(Keys.fwName)
        it.remove(Keys.fwUrl)
        it[Keys.fwChecked] = checkedAt
    }

    suspend fun dismissFirmware(version: String) = store.edit { it[Keys.fwDismissed] = version }

    suspend fun setDynamicColor(enabled: Boolean) = store.edit { it[Keys.dynamicColor] = enabled }

    suspend fun setDefaultLayout(layout: KeyboardLayout) = store.edit { it[Keys.defaultLayout] = layout.name }

    suspend fun setDefaultTypingDelay(ms: Int) =
        store.edit { it[Keys.defaultTypingDelay] = ms.coerceIn(0, ScriptLimits.MAX_TYPING_DELAY_MS) }

    suspend fun setAutoReconnect(enabled: Boolean) = store.edit { it[Keys.autoReconnect] = enabled }

    suspend fun setLastDevice(address: String?) = store.edit {
        if (address == null) it.remove(Keys.lastDevice) else it[Keys.lastDevice] = address
    }

    suspend fun setSelectedScript(id: Long?) = store.edit {
        if (id == null) it.remove(Keys.selectedScript) else it[Keys.selectedScript] = id
    }

    suspend fun setConfirmBeforeStart(enabled: Boolean) = store.edit { it[Keys.confirmBeforeStart] = enabled }

    suspend fun setPlayStartAnimation(enabled: Boolean) = store.edit { it[Keys.playAnimation] = enabled }

    suspend fun setStartDelay(ms: Int) = store.edit { it[Keys.startDelay] = ms.coerceIn(0, 30000) }

    suspend fun setAbortOnError(enabled: Boolean) = store.edit { it[Keys.abortOnError] = enabled }

    suspend fun setStopOnDisconnect(enabled: Boolean) = store.edit { it[Keys.stopOnDisconnect] = enabled }

    suspend fun setEditorFontSize(sp: Int) = store.edit { it[Keys.editorFont] = sp.coerceIn(10, 24) }

    suspend fun setEditorLineNumbers(enabled: Boolean) = store.edit { it[Keys.editorLineNumbers] = enabled }

    suspend fun setOutputMode(mode: OutputMode) = store.edit { it[Keys.outputMode] = mode.name }

    suspend fun setBleName(name: String) = store.edit { it[Keys.bleName] = name }

    suspend fun setTargetDevice(target: TargetDevice) = store.edit { it[Keys.targetDevice] = target.name }

    suspend fun setEditorSyntaxHighlight(enabled: Boolean) = store.edit { it[Keys.editorHighlight] = enabled }

    suspend fun recordExecution(execution: LastExecution) = store.edit {
        it[Keys.lastExecTime] = execution.timestamp
        it[Keys.lastExecName] = execution.scriptName
        it[Keys.lastExecOutcome] = execution.outcome
    }
}
