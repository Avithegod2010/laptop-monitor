package io.github.avithegod.laptopmonitor.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.avithegod.laptopmonitor.data.ApiClient
import io.github.avithegod.laptopmonitor.data.ApiException
import io.github.avithegod.laptopmonitor.data.AppSettings
import io.github.avithegod.laptopmonitor.data.FileDownloads
import io.github.avithegod.laptopmonitor.data.FsEntry
import io.github.avithegod.laptopmonitor.data.FsRoot
import io.github.avithegod.laptopmonitor.data.HistorySample
import io.github.avithegod.laptopmonitor.data.SettingsStore
import io.github.avithegod.laptopmonitor.data.StatusResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class MonitorUiState(
    val loading: Boolean = false,
    val status: StatusResponse? = null,
    val history: List<HistorySample> = emptyList(),
    val error: String? = null,
    val lastUpdated: Long? = null,
    val settings: AppSettings = AppSettings(),
    val actionInProgress: String? = null,
    val message: String? = null,
    val settingsLoaded: Boolean = false,
    val fsRoots: List<FsRoot> = emptyList(),
    val fsPath: String? = null,
    val fsParent: String? = null,
    val fsEntries: List<FsEntry> = emptyList(),
    val fsLoading: Boolean = false,
    val fsTruncated: Boolean = false,
    val fsError: String? = null,
    val fsDownloading: String? = null,
)

class MonitorViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SettingsStore(application)
    private val _state = MutableStateFlow(MonitorUiState())
    val state: StateFlow<MonitorUiState> = _state.asStateFlow()

    private var settings = AppSettings()
    private var initialized = false
    private var refreshing = false
    private var autoJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching { store.migrateSecrets() }
            store.settings.collect { incoming ->
                val first = !initialized
                initialized = true
                val changed = incoming != settings
                settings = incoming
                _state.update { it.copy(settings = incoming, settingsLoaded = true) }
                if (first || changed) refresh(silent = !first)
            }
        }
    }

    fun refresh(silent: Boolean = false) {
        val current = settings
        if (current.baseUrl.isBlank() || current.token.isBlank()) {
            _state.update {
                it.copy(loading = false, error = "Add the laptop's URL and token in Settings.")
            }
            return
        }
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            if (!silent) _state.update { it.copy(loading = true, error = null) }
            try {
                val api = ApiClient(current.baseUrl, current.token)
                val status = api.status()
                val history = runCatching { api.history(24) }.getOrNull()
                _state.update {
                    it.copy(
                        loading = false,
                        status = status,
                        history = history?.samples ?: it.history,
                        error = null,
                        lastUpdated = System.currentTimeMillis(),
                    )
                }
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = friendly(error)) }
            } finally {
                refreshing = false
            }
        }
    }

    fun saveSettings(newSettings: AppSettings, test: Boolean = false) {
        val normalized = settings.copy(
            baseUrl = newSettings.baseUrl.trim().trimEnd('/'),
            token = newSettings.token.trim(),
            pin = newSettings.pin.trim(),
        )
        settings = normalized
        _state.update {
            it.copy(
                settings = normalized,
                message = if (test) "Testing connection…" else "Settings saved",
            )
        }
        viewModelScope.launch {
            store.save(normalized)
            if (test) refresh(silent = false)
        }
    }

    fun setTheme(themeId: String) = updateAppearance(themeId = themeId)

    fun setThemeMode(mode: String) = updateAppearance(themeMode = mode)

    fun setHaptics(enabled: Boolean) = updateAppearance(hapticsEnabled = enabled)

    fun setAppLock(enabled: Boolean) = updateAppearance(appLockEnabled = enabled)

    private fun updateAppearance(
        themeId: String = settings.themeId,
        themeMode: String = settings.themeMode,
        hapticsEnabled: Boolean = settings.hapticsEnabled,
        appLockEnabled: Boolean = settings.appLockEnabled,
    ) {
        val updated = settings.copy(
            themeId = themeId,
            themeMode = themeMode,
            hapticsEnabled = hapticsEnabled,
            appLockEnabled = appLockEnabled,
        )
        if (updated == settings) return
        settings = updated
        _state.update { it.copy(settings = updated) }
        viewModelScope.launch { store.save(updated) }
    }

    fun performAction(action: String, target: String? = null) {
        val current = settings
        when {
            current.baseUrl.isBlank() || current.token.isBlank() -> {
                _state.update { it.copy(message = "Set the server URL and token in Settings.") }
                return
            }
            current.pin.isBlank() -> {
                _state.update { it.copy(message = "Set the action PIN in Settings first.") }
                return
            }
        }
        viewModelScope.launch {
            _state.update { it.copy(actionInProgress = action) }
            val outcome = runCatching {
                ApiClient(current.baseUrl, current.token).action(action, target, current.pin)
            }
            val label = action.replace('_', ' ').replaceFirstChar { it.uppercase() }
            _state.update {
                it.copy(
                    actionInProgress = null,
                    message = outcome.fold(
                        onSuccess = { "$label request sent." },
                        onFailure = { error -> friendly(error) },
                    ),
                )
            }
        }
    }

    fun startAutoRefresh() {
        if (autoJob?.isActive == true) return
        autoJob = viewModelScope.launch {
            while (isActive) {
                delay(10 * 60 * 1000L)
                refresh(silent = true)
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    // ---------------------------------------------------------------- files

    fun loadFiles(refresh: Boolean = false) {
        val current = settings
        if (current.baseUrl.isBlank() || current.token.isBlank()) {
            _state.update { it.copy(fsError = "Add the laptop's URL and token in Settings.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(fsLoading = true, fsError = null) }
            runCatching { ApiClient(current.baseUrl, current.token).fsRoots() }.fold(
                onSuccess = { response ->
                    val known = _state.value.fsPath
                    _state.update { it.copy(fsRoots = response.roots) }
                    val target = if (!refresh && known != null) {
                        known
                    } else {
                        response.roots.firstOrNull()?.path
                    }
                    if (target != null) {
                        openPath(target)
                    } else {
                        _state.update {
                            it.copy(fsLoading = false, fsError = "No folders are shared on the laptop.")
                        }
                    }
                },
                onFailure = { error ->
                    _state.update { it.copy(fsLoading = false, fsError = friendly(error)) }
                },
            )
        }
    }

    fun openPath(path: String) {
        val current = settings
        if (current.baseUrl.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(fsLoading = true, fsError = null, fsPath = path) }
            runCatching { ApiClient(current.baseUrl, current.token).fsList(path) }.fold(
                onSuccess = { listing ->
                    _state.update {
                        it.copy(
                            fsLoading = false,
                            fsPath = listing.path,
                            fsParent = listing.parent,
                            fsEntries = listing.entries,
                            fsTruncated = listing.truncated,
                        )
                    }
                },
                onFailure = { error ->
                    _state.update { it.copy(fsLoading = false, fsError = friendly(error)) }
                },
            )
        }
    }

    fun openParent() {
        _state.value.fsParent?.let(::openPath)
    }

    fun download(entry: FsEntry) {
        val current = settings
        if (current.baseUrl.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(fsDownloading = entry.name) }
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    val api = ApiClient(current.baseUrl, current.token)
                    FileDownloads.save(getApplication(), entry.name) { sink ->
                        api.downloadTo(entry.path, sink)
                    }
                }
            }
            _state.update {
                it.copy(
                    fsDownloading = null,
                    message = outcome.fold({ text -> text }, { error -> friendly(error) }),
                )
            }
        }
    }

    private fun friendly(error: Throwable): String = when (error) {
        is ApiException -> when (error.code) {
            401 -> "Token rejected. Check the token in Settings."
            403 -> "PIN rejected. Check the action PIN in Settings."
            else -> error.message ?: "HTTP ${error.code}"
        }
        is SocketTimeoutException -> "The laptop did not answer in time."
        is ConnectException -> "Cannot reach the laptop. Is it awake and on the same Wi-Fi?"
        is UnknownHostException -> "Unknown server address."
        else -> error.message ?: "Something went wrong."
    }
}
