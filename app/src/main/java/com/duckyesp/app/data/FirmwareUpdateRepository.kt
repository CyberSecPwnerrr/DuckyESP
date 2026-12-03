package com.duckyesp.app.data

import com.duckyesp.app.AppLinks
import com.duckyesp.app.data.github.GithubClient
import com.duckyesp.app.data.github.GithubException
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.domain.firmware.FirmwareUpdateState
import com.duckyesp.app.domain.firmware.FirmwareVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FirmwareUpdateRepository(
    private val github: GithubClient,
    private val settings: SettingsRepository,
    device: DeviceRepository,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val checking = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    private val installed: StateFlow<FirmwareVersion?> = device.info
        .map { info -> info?.let { FirmwareVersion(it.firmwareMajor, it.firmwareMinor, it.firmwarePatch) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val state: StateFlow<FirmwareUpdateState> = combine(installed, settings.settings, checking, error) { version, prefs, busy, err ->
        FirmwareUpdateState(
            installed = version,
            latest = prefs.latestFirmware,
            dismissedVersion = prefs.dismissedFirmware,
            checking = busy,
            error = err,
            checkedAt = prefs.firmwareCheckedAt
        )
    }.stateIn(scope, SharingStarted.Eagerly, FirmwareUpdateState())

    init {
        scope.launch {
            installed.filterNotNull().distinctUntilChanged().collect { check(force = false) }
        }
    }

    fun check(force: Boolean) {
        if (checking.value) return
        scope.launch {
            val prefs = settings.settings.first()
            val now = clock()
            val fresh = prefs.latestFirmware != null && now - prefs.firmwareCheckedAt in 0 until CACHE_MS
            if (!force && fresh) return@launch
            checking.value = true
            error.value = null
            try {
                val ref = com.duckyesp.app.domain.github.GithubRepoRef.parse(AppLinks.GITHUB)
                    ?: throw GithubException("Firmware repository link is invalid")
                val release = github.latestRelease(ref.owner, ref.repo)
                if (release == null) settings.recordFirmwareCheckWithoutRelease(now) else settings.recordFirmwareCheck(release, now)
                if (release == null && force) error.value = "No firmware release has been published yet."
            } catch (e: GithubException) {
                if (force) error.value = e.message
            } finally {
                checking.value = false
            }
        }
    }

    fun dismiss(version: String) {
        scope.launch { settings.dismissFirmware(version) }
    }

    fun clearError() {
        error.value = null
    }

    private companion object {
        const val CACHE_MS = 6L * 60 * 60 * 1000
    }
}
