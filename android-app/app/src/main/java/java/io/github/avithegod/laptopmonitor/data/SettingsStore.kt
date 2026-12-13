package io.github.avithegod.laptopmonitor.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "laptop_monitor")

data class AppSettings(
    val baseUrl: String = "http://192.168.1.20:8765",
    val token: String = "",
    val pin: String = "",
    val themeId: String = "neon_mint",
    val themeMode: String = "system",
    val hapticsEnabled: Boolean = true,
    val appLockEnabled: Boolean = false,
)

private object Keys {
    val baseUrl = stringPreferencesKey("base_url")
    val token = stringPreferencesKey("token")
    val pin = stringPreferencesKey("pin")
    val themeId = stringPreferencesKey("theme_id")
    val themeMode = stringPreferencesKey("theme_mode")
    val haptics = booleanPreferencesKey("haptics_enabled")
    val appLock = booleanPreferencesKey("app_lock_enabled")
}

/**
 * Settings live in DataStore. The token and PIN are never written in plaintext:
 * both go through [SecretStore], which keeps the key inside the Android Keystore.
 */
class SettingsStore(private val context: Context) {

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs -> prefs.toSettings() }

    suspend fun save(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.baseUrl] = settings.baseUrl.trim()
            prefs[Keys.token] = SecretStore.encrypt(settings.token.trim())
            prefs[Keys.pin] = SecretStore.encrypt(settings.pin.trim())
            prefs[Keys.themeId] = settings.themeId
            prefs[Keys.themeMode] = settings.themeMode
            prefs[Keys.haptics] = settings.hapticsEnabled
            prefs[Keys.appLock] = settings.appLockEnabled
        }
    }

    /** Rewrites any legacy plaintext token/PIN in place, once, on launch. */
    suspend fun migrateSecrets() {
        context.dataStore.edit { prefs ->
            val token = prefs[Keys.token].orEmpty()
            val pin = prefs[Keys.pin].orEmpty()
            if (token.isNotEmpty() && !SecretStore.isEncrypted(token)) {
                prefs[Keys.token] = SecretStore.encrypt(token)
            }
            if (pin.isNotEmpty() && !SecretStore.isEncrypted(pin)) {
                prefs[Keys.pin] = SecretStore.encrypt(pin)
            }
        }
    }

    private fun Preferences.toSettings(): AppSettings =
        AppSettings(
            baseUrl = this[Keys.baseUrl] ?: "http://192.168.1.20:8765",
            token = SecretStore.decrypt(this[Keys.token].orEmpty()),
            pin = SecretStore.decrypt(this[Keys.pin].orEmpty()),
            themeId = this[Keys.themeId] ?: "neon_mint",
            themeMode = this[Keys.themeMode] ?: "system",
            hapticsEnabled = this[Keys.haptics] ?: true,
            appLockEnabled = this[Keys.appLock] ?: false,
        )
}
