package io.github.avithegod.laptopmonitor.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.avithegod.laptopmonitor.R

@Composable
fun AppRoot(viewModel: MonitorViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaptopMonitorTheme(themeId = state.settings.themeId, mode = state.settings.themeMode) {
        val view = LocalView.current
        val haptics = remember(view, state.settings.hapticsEnabled) {
            AppHaptics(view, state.settings.hapticsEnabled)
        }
        CompositionLocalProvider(LocalAppHaptics provides haptics) {
            AppLockGate(
                enabled = state.settings.appLockEnabled,
                settingsLoaded = state.settingsLoaded,
                onDisableLock = { viewModel.setAppLock(false) },
            ) {
                MonitorScaffold(state, viewModel)
            }
        }
    }
}

@Composable
private fun MonitorScaffold(state: MonitorUiState, viewModel: MonitorViewModel) {
    val haptics = LocalAppHaptics.current
    val snackbar = remember { SnackbarHostState() }
    var screen by rememberSaveable { mutableStateOf(Screen.Dashboard) }

    LaunchedEffect(Unit) { viewModel.startAutoRefresh() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh(silent = true) }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbar.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                NavigationBarItem(
                    selected = screen == Screen.Dashboard,
                    onClick = {
                        haptics?.tick()
                        screen = Screen.Dashboard
                    },
                    icon = { Icon(Icons.Filled.Dashboard, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_status)) },
                    colors = navItemColors(),
                )
                NavigationBarItem(
                    selected = screen == Screen.Files,
                    onClick = {
                        haptics?.tick()
                        screen = Screen.Files
                        viewModel.loadFiles()
                    },
                    icon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_files)) },
                    colors = navItemColors(),
                )
                NavigationBarItem(
                    selected = screen == Screen.Settings,
                    onClick = {
                        haptics?.tick()
                        screen = Screen.Settings
                    },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_settings)) },
                    colors = navItemColors(),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Crossfade(
                targetState = screen,
                animationSpec = tween(180),
                label = "screen",
            ) { current ->
                when (current) {
                    Screen.Dashboard -> DashboardScreen(
                        state = state,
                        onRefresh = {
                            haptics?.tick()
                            viewModel.refresh(silent = false)
                        },
                        onAction = { action, target ->
                            viewModel.performAction(action, target)
                        },
                    )
                    Screen.Files -> FilesScreen(
                        state = state,
                        onOpen = { viewModel.openPath(it) },
                        onUp = { viewModel.openParent() },
                        onRoot = { viewModel.openPath(it) },
                        onDownload = { viewModel.download(it) },
                        onRefresh = { viewModel.loadFiles(refresh = true) },
                    )
                    Screen.Settings -> SettingsScreen(
                        state = state,
                        onSave = { viewModel.saveSettings(it) },
                        onSaveAndTest = { viewModel.saveSettings(it, test = true) },
                        onTheme = { viewModel.setTheme(it) },
                        onMode = { viewModel.setThemeMode(it) },
                        onHaptics = { viewModel.setHaptics(it) },
                        onAppLock = { viewModel.setAppLock(it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun navItemColors(): NavigationBarItemColors = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedTextColor = MaterialTheme.colorScheme.primary,
    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

private enum class Screen { Dashboard, Files, Settings }
