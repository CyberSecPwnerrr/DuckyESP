package com.duckyesp.app

import android.content.Context
import com.duckyesp.app.data.DeviceRepository
import com.duckyesp.app.data.FirmwareUpdateRepository
import com.duckyesp.app.data.ScriptRepository
import com.duckyesp.app.data.ble.BleScanner
import com.duckyesp.app.data.db.AppDatabase
import com.duckyesp.app.data.files.ScriptFileIo
import com.duckyesp.app.data.github.GithubClient
import com.duckyesp.app.data.prefs.SettingsRepository
import com.duckyesp.app.data.security.KeystoreCredentialStore
import com.duckyesp.app.domain.protocol.CredentialStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val database: AppDatabase by lazy { AppDatabase.create(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val scriptRepository: ScriptRepository by lazy { ScriptRepository(database.scriptDao()) }
    val githubClient: GithubClient by lazy { GithubClient() }
    val scriptFileIo: ScriptFileIo by lazy { ScriptFileIo(appContext) }
    val credentialStore: CredentialStore by lazy { KeystoreCredentialStore(appContext) }
    val deviceRepository: DeviceRepository by lazy {
        DeviceRepository(
            context = appContext,
            scanner = BleScanner(appContext),
            credentials = credentialStore,
            settings = settingsRepository,
            scope = applicationScope
        )
    }
    val firmwareUpdates: FirmwareUpdateRepository by lazy {
        FirmwareUpdateRepository(githubClient, settingsRepository, deviceRepository, applicationScope)
    }
}
