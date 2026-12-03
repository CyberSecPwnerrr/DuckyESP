package com.duckyesp.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.duckyesp.app.AppContainer
import com.duckyesp.app.ui.device.DeviceViewModel
import com.duckyesp.app.ui.editor.EditorViewModel
import com.duckyesp.app.ui.home.HomeViewModel
import com.duckyesp.app.ui.library.LibraryViewModel
import com.duckyesp.app.ui.scripts.ScriptsViewModel
import com.duckyesp.app.ui.settings.SettingsViewModel

class AppViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T = when {
        modelClass.isAssignableFrom(HomeViewModel::class.java) ->
            HomeViewModel(
                container.deviceRepository,
                container.scriptRepository,
                container.settingsRepository,
                container.firmwareUpdates
            ) as T
        modelClass.isAssignableFrom(ScriptsViewModel::class.java) ->
            ScriptsViewModel(container.scriptRepository, container.settingsRepository, container.scriptFileIo) as T
        modelClass.isAssignableFrom(DeviceViewModel::class.java) ->
            DeviceViewModel(container.deviceRepository, container.settingsRepository, container.firmwareUpdates) as T
        modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
            SettingsViewModel(container.settingsRepository, container.deviceRepository) as T
        modelClass.isAssignableFrom(LibraryViewModel::class.java) ->
            LibraryViewModel(container.githubClient, container.scriptRepository, container.settingsRepository) as T
        else -> throw IllegalArgumentException("Unknown ViewModel ${modelClass.name}")
    }

    fun editor(scriptId: Long): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
            EditorViewModel(
                scriptId,
                container.scriptRepository,
                container.settingsRepository,
                container.scriptFileIo
            ) as T
    }
}

val LocalViewModelFactory = staticCompositionLocalOf<AppViewModelFactory> {
    error("AppViewModelFactory not provided")
}
