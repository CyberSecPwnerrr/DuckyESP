package com.duckyesp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.duckyesp.app.data.prefs.AppSettings
import com.duckyesp.app.ui.AppViewModelFactory
import com.duckyesp.app.ui.LocalViewModelFactory
import com.duckyesp.app.ui.nav.AppNav
import com.duckyesp.app.ui.theme.DuckyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as DuckyApp).container
        container.deviceRepository
        container.firmwareUpdates
        setContent {
            val factory = remember { AppViewModelFactory(container) }
            val settings by container.settingsRepository.settings.collectAsState(initial = AppSettings())
            DuckyTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                palette = settings.palette,
                amoled = settings.amoled
            ) {
                CompositionLocalProvider(LocalViewModelFactory provides factory) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        AppNav()
                    }
                }
            }
        }
    }
}
