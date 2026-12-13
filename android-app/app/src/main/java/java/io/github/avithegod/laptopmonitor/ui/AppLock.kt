package io.github.avithegod.laptopmonitor.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

object AppLock {

    /** Re-lock after this long in the background, so quick app switches stay smooth. */
    const val RELOCK_AFTER_MS = 60_000L

    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canAuthenticate(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) ==
            BiometricManager.BIOMETRIC_SUCCESS

    fun promptInfo(): BiometricPrompt.PromptInfo =
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Laptop Monitor")
            .setSubtitle("Your token and controls are protected")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
}

/**
 * Shows [content] unless the app lock is enabled and the app is locked: on cold start,
 * and again after a spell in the background.
 */
@Composable
fun AppLockGate(
    enabled: Boolean,
    settingsLoaded: Boolean,
    onDisableLock: () -> Unit,
    content: @Composable () -> Unit,
) {
    var locked by rememberSaveable { mutableStateOf(false) }
    var initialised by remember { mutableStateOf(false) }
    var backgroundedAt by remember { mutableLongStateOf(0L) }

    LaunchedEffect(settingsLoaded, enabled) {
        if (!initialised && settingsLoaded) {
            initialised = true
            locked = enabled
        } else if (initialised && !enabled) {
            locked = false
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (initialised && enabled) backgroundedAt = System.currentTimeMillis()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (
            initialised && enabled && backgroundedAt > 0L &&
            System.currentTimeMillis() - backgroundedAt > AppLock.RELOCK_AFTER_MS
        ) {
            locked = true
        }
    }

    Crossfade(targetState = locked, label = "app-lock") { isLocked ->
        if (isLocked) {
            LockScreen(
                onUnlock = { locked = false },
                onDisableLock = {
                    locked = false
                    onDisableLock()
                },
            )
        } else {
            content()
        }
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit, onDisableLock: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val available = remember(context) { AppLock.canAuthenticate(context) }
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val unlockState = rememberUpdatedState(onUnlock)
    var message by remember { mutableStateOf<String?>(null) }
    val haptics = LocalAppHaptics.current

    val prompt = remember(activity, executor) {
        activity?.let { host ->
            BiometricPrompt(
                host,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult,
                    ) {
                        message = null
                        unlockState.value()
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        message = errString.toString()
                    }

                    override fun onAuthenticationFailed() {
                        message = "Not recognised. Try again."
                    }
                },
            )
        }
    }

    LaunchedEffect(prompt, available) {
        if (prompt != null && available) {
            prompt.authenticate(AppLock.promptInfo())
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "Laptop Monitor is locked",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                message ?: if (available) {
                    "Use your fingerprint or screen lock to continue."
                } else {
                    "No fingerprint or screen lock is set up on this phone."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (message != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            if (available) {
                Button(
                    onClick = {
                        haptics?.confirm()
                        prompt?.authenticate(AppLock.promptInfo())
                    },
                    enabled = prompt != null,
                ) {
                    Text("Unlock")
                }
            } else {
                TextButton(onClick = onDisableLock) {
                    Text("Turn off app lock")
                }
            }
        }
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return null
}
