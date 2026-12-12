package app.projectvault.android.feature.authentication

import app.projectvault.android.ui.components.announceWhenShown
import app.projectvault.android.ui.components.screenHeading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.projectvault.android.data.AuthOutcome
import app.projectvault.android.data.BiometricStart
import app.projectvault.android.data.VaultController
import app.projectvault.android.data.VaultState
import app.projectvault.android.security.findFragmentActivity
import app.projectvault.android.security.showBiometricPrompt
import app.projectvault.android.security.strongBiometricsAvailable
import app.projectvault.android.ui.components.PasswordField
import app.projectvault.android.ui.components.formatWait
import app.projectvault.android.ui.components.message
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Spec §9 screen 2. Nothing from the vault is shown here: no names, no counts. */
@Composable
fun UnlockScreen(controller: VaultController, state: VaultState.Locked) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val password = remember { TextFieldState() }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Start from the stored wait, not 0: otherwise reopening the app hid the timer and re-enabled Unlock,
    // so attempts looked like they counted when the controller was refusing them unchecked (tester bug).
    var waitSeconds by remember { mutableLongStateOf(controller.secondsToWait()) }
    val canUseBiometric = state.biometricEnabled && strongBiometricsAvailable(context)

    LaunchedEffect(waitSeconds) {
        if (waitSeconds > 0) { delay(1000); waitSeconds -= 1; if (waitSeconds == 0L) message = null }
    }

    fun handle(outcome: AuthOutcome) {
        working = false
        if (outcome is AuthOutcome.Throttled) {
            waitSeconds = outcome.seconds
            message = null // the live countdown below says it
        } else {
            message = outcome.message()
        }
    }

    fun biometric() {
        when (val start = controller.startBiometricUnlock()) {
            is BiometricStart.Ready -> showBiometricPrompt(
                context.findFragmentActivity(), "Unlock Project Vault", "Use your fingerprint or face", start.cipher,
                onSuccess = { authorised -> working = true; scope.launch { handle(controller.unlockWithBiometric(authorised)) } },
                onError = { msg -> if (msg != null) message = msg },
            )
            BiometricStart.WasReset -> message = "Fingerprint unlock was reset because your phone's fingerprints or screen lock changed. Unlock with your master password."
            BiometricStart.NotSetUp -> Unit
        }
    }

    // Offer the fingerprint prompt whenever this screen is actually in front of the user. Not while
    // in the background: a prompt prepared then can go stale (e.g. a fingerprint added meanwhile).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        waitSeconds = controller.secondsToWait() // the wall clock kept running while the app was away
        if (canUseBiometric && !working) biometric()
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Project Vault", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            Text("Locked", style = MaterialTheme.typography.titleMedium)
            if (state.biometricWasReset) {
                Text("Fingerprint unlock was reset because your phone's fingerprints or screen lock changed. Unlock with your master password.")
            }
            val wipeAfter = remember { controller.wipeAfterFailures }
            if (wipeAfter > 0) {
                val left = (wipeAfter - controller.failedAttempts).coerceAtLeast(0)
                Text(
                    "This vault erases itself after $wipeAfter wrong passwords ($left tries left).",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            PasswordField(password, "Master password", "unlock-password")
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("unlock-message").announceWhenShown()) }
            if (waitSeconds > 0) {
                Text(
                    "Too many wrong attempts. Try again in ${formatWait(waitSeconds)}.",
                    modifier = Modifier.testTag("unlock-wait").announceWhenShown(),
                )
            }
            if (working) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Text("Unlocking…")
                }
            } else {
                Button(
                    enabled = waitSeconds == 0L,
                    onClick = {
                        working = true
                        message = null
                        scope.launch {
                            val outcome = controller.unlockWithPassword(password.text)
                            password.clearText()
                            handle(outcome)
                        }
                    },
                    modifier = Modifier.testTag("unlock"),
                ) { Text("Unlock") }
                if (canUseBiometric) OutlinedButton(onClick = ::biometric) { Text("Use fingerprint") }
            }
        }
    }
}
