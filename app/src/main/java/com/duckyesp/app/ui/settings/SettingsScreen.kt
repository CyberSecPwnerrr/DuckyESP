package com.duckyesp.app.ui.settings

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duckyesp.app.AppLinks
import com.duckyesp.app.BuildConfig
import com.duckyesp.app.data.prefs.AppPalette
import com.duckyesp.app.data.prefs.ThemeMode
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.ui.LocalViewModelFactory
import com.duckyesp.app.ui.components.InfoRow
import com.duckyesp.app.ui.components.SectionCard
import com.duckyesp.app.ui.components.SwitchRow

@Composable
fun SettingsScreen() {
    val vm: SettingsViewModel = viewModel(factory = LocalViewModelFactory.current)
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state.settings
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbar.showSnackbar(message)
            vm.dismissMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)

            SectionCard(title = "Appearance") {
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach {
                        FilterChip(selected = s.themeMode == it, onClick = { vm.setThemeMode(it) }, label = { Text(it.label) })
                    }
                }
                val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                if (dynamicAvailable) {
                    SwitchRow("Dynamic color", "Use colors from your wallpaper", s.dynamicColor, vm::setDynamicColor)
                }
                val paletteLocked = dynamicAvailable && s.dynamicColor
                Spacer(Modifier.height(8.dp))
                Text("Color palette", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppPalette.entries.forEach { palette ->
                        FilterChip(
                            selected = s.palette == palette,
                            onClick = { vm.setPalette(palette) },
                            enabled = !paletteLocked,
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(palette.swatch)),
                                    contentAlignment = Alignment.Center
                                ) {}
                            },
                            label = { Text(palette.label) }
                        )
                    }
                }
                if (paletteLocked) {
                    Text(
                        "Turn off dynamic color to choose a palette.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SwitchRow("Pure black", "Use a true black background in dark mode", s.amoled, vm::setAmoled)
            }

            SectionCard(title = "Scripts") {
                Text("Default keyboard layout", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KeyboardLayout.entries.forEach {
                        FilterChip(selected = s.defaultLayout == it, onClick = { vm.setDefaultLayout(it) }, label = { Text(it.displayName) })
                    }
                }
                Spacer(Modifier.height(16.dp))
                var delayDraft by remember(s.defaultTypingDelayMs) { mutableFloatStateOf(s.defaultTypingDelayMs.toFloat()) }
                Text("Default typing delay: ${delayDraft.toInt()} ms", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = delayDraft,
                    onValueChange = { delayDraft = it },
                    onValueChangeFinished = { vm.setDefaultTypingDelay(delayDraft.toInt()) },
                    valueRange = 0f..200f
                )
            }

            SectionCard(title = "Running") {
                SwitchRow("Confirm before starting", "Ask before a script types on the computer", s.confirmBeforeStart, vm::setConfirmBeforeStart)
                SwitchRow("Start animation", "Show the duck plugging in before a run", s.playStartAnimation, vm::setPlayAnimation)
                var startDraft by remember(s.startDelayMs) { mutableFloatStateOf(s.startDelayMs.toFloat()) }
                Spacer(Modifier.height(8.dp))
                Text("Start delay: ${startDraft.toInt()} ms", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Time the device waits before typing so the computer can finish enumerating the keyboard.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = startDraft,
                    onValueChange = { startDraft = it },
                    onValueChangeFinished = { vm.setStartDelay(startDraft.toInt()) },
                    valueRange = 0f..10000f
                )
                SwitchRow("Abort on error", "Stop the script if a command fails on the device", s.abortOnError, vm::setAbortOnError)
                SwitchRow("Stop when phone disconnects", "Stop typing if the Bluetooth link is lost", s.stopOnDisconnect, vm::setStopOnDisconnect)
                if (!state.connected) {
                    Text(
                        "Device options are applied the next time you connect.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SectionCard(title = "Connection") {
                SwitchRow("Auto reconnect", "Try to reconnect when the link drops", s.autoReconnect, vm::setAutoReconnect)
            }

            SectionCard(title = "Editor") {
                var fontDraft by remember(s.editorFontSizeSp) { mutableFloatStateOf(s.editorFontSizeSp.toFloat()) }
                Text("Font size: ${fontDraft.toInt()} sp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = fontDraft,
                    onValueChange = { fontDraft = it },
                    onValueChangeFinished = { vm.setEditorFontSize(fontDraft.toInt()) },
                    valueRange = 10f..24f,
                    steps = 13
                )
                SwitchRow("Line numbers", null, s.editorLineNumbers, vm::setEditorLineNumbers)
                SwitchRow("Syntax highlighting", null, s.editorSyntaxHighlight, vm::setEditorHighlight)
            }

            SectionCard(title = "About") {
                InfoRow("App version", BuildConfig.VERSION_NAME)
                InfoRow("Purpose", "Authorized keyboard automation and testing")
                InfoRow("Made by", AppLinks.AUTHOR)
                Spacer(Modifier.height(12.dp))
                val uriHandler = LocalUriHandler.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri(AppLinks.GITHUB) } },
                        modifier = Modifier.weight(1f)
                    ) { Text("GitHub") }
                    Button(
                        onClick = { runCatching { uriHandler.openUri(AppLinks.KOFI) } },
                        modifier = Modifier.weight(1f)
                    ) { Text("Buy me a Ko-fi") }
                }
            }
        }
    }
}
