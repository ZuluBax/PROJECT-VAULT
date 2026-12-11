package app.projectvault.android.feature.securitysettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.projectvault.android.data.AppPreferences
import app.projectvault.android.data.KdfProfile
import app.projectvault.android.data.WIPE_OPTIONS
import app.projectvault.android.data.AuthOutcome
import app.projectvault.android.data.LockTimeout
import app.projectvault.android.data.VaultController
import app.projectvault.android.security.findFragmentActivity
import app.projectvault.android.security.showBiometricPrompt
import app.projectvault.android.security.strongBiometricsAvailable
import app.projectvault.android.ui.components.PasswordField
import app.projectvault.android.ui.components.PasswordStrengthMeter
import app.projectvault.android.ui.components.message
import kotlinx.coroutines.launch

/** Spec §9 screen 6. */
@Composable
fun SecurityCentreScreen(controller: VaultController, preferences: AppPreferences, onBackupRestore: () -> Unit, onReport: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var biometricOn by remember { mutableStateOf(controller.biometricEnabled) }
    var bioMessage by remember { mutableStateOf<String?>(null) }
    var askPasswordForBio by remember { mutableStateOf(false) }
    val bioPassword = remember { TextFieldState() }
    val current = remember { TextFieldState() }
    val newPw = remember { TextFieldState() }
    val confirm = remember { TextFieldState() }
    var pwMessage by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var timeout by remember { mutableStateOf(preferences.lockTimeout) }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Security", style = MaterialTheme.typography.headlineMedium)
            Button(onClick = onReport, modifier = Modifier.testTag("open-report")) { Text("Security report") }
            Button(onClick = onBackupRestore, modifier = Modifier.testTag("open-backup")) { Text("Backup & restore") }
            HorizontalDivider()

            // ---- Biometric unlock
            Text("Fingerprint / face unlock", style = MaterialTheme.typography.titleMedium)
            when {
                !strongBiometricsAvailable(context) && !biometricOn ->
                    Text("Not available: set up a fingerprint (or Class 3 face unlock) in your phone's settings first.")
                biometricOn -> {
                    val key = controller.biometricKeyDescription()
                    // Spec §11: don't assume every phone has secure key hardware. Say what this one has.
                    val where = when {
                        key == null -> "On, but the key couldn't be inspected."
                        key.strongBox == true -> "On. The key is in your phone's separate StrongBox security chip and needs your fingerprint every time."
                        key.inSecureHardware -> "On. The key is in your phone's secure hardware (TEE) and needs your fingerprint every time."
                        else -> "On, but this phone keeps the key in software only (it has no secure key hardware). That's weaker than on most phones; your master password protection is unaffected."
                    }
                    Text(where)
                    OutlinedButton(onClick = {
                        scope.launch { controller.disableBiometric(); biometricOn = false; bioMessage = "Fingerprint unlock turned off." }
                    }) { Text("Turn off") }
                }
                askPasswordForBio -> {
                    Text("Enter your master password to turn on fingerprint unlock.")
                    PasswordField(bioPassword, "Master password", "bio-password")
                    Button(enabled = !working, onClick = {
                        working = true
                        scope.launch {
                            val outcome = controller.verifyPassword(bioPassword.text)
                            bioPassword.clearText()
                            working = false
                            if (outcome != AuthOutcome.Success) { bioMessage = outcome.message(); return@launch }
                            val cipher = controller.startBiometricEnrolment()
                            if (cipher == null) { bioMessage = "Couldn't set up biometric unlock on this phone."; return@launch }
                            showBiometricPrompt(
                                context.findFragmentActivity(), "Turn on biometric unlock", "Confirm it's you", cipher,
                                onSuccess = { authorised ->
                                    scope.launch {
                                        biometricOn = controller.finishBiometricEnrolment(authorised)
                                        askPasswordForBio = false
                                        bioMessage = if (biometricOn) "Fingerprint unlock is on." else "Couldn't turn on biometric unlock."
                                    }
                                },
                                onError = { msg -> bioMessage = msg ?: "Cancelled." },
                            )
                        }
                    }) { Text("Continue") }
                    TextButton(onClick = { askPasswordForBio = false; bioPassword.clearText() }) { Text("Cancel") }
                }
                else -> Button(onClick = { askPasswordForBio = true; bioMessage = null }) { Text("Turn on") }
            }
            bioMessage?.let { Text(it) }
            HorizontalDivider()

            // ---- Change master password
            Text("Change master password", style = MaterialTheme.typography.titleMedium)
            PasswordField(current, "Current password", "current-password")
            PasswordField(newPw, "New password", "change-new-password")
            PasswordStrengthMeter(newPw.text)
            PasswordField(confirm, "Type the new password again", "change-confirm-password")
            pwMessage?.let { Text(it) }
            Button(enabled = !working, onClick = {
                if (newPw.text.toString() != confirm.text.toString()) { pwMessage = "The new passwords don't match."; return@Button }
                working = true
                scope.launch {
                    val outcome = controller.changePassword(current.text, newPw.text)
                    working = false
                    if (outcome == AuthOutcome.Success) {
                        current.clearText(); newPw.clearText(); confirm.clearText()
                        pwMessage = "Master password changed. Your accounts were kept."
                    } else {
                        pwMessage = outcome.message()
                    }
                }
            }) { Text("Change password") }
            HorizontalDivider()

            // ---- Auto-lock
            Text("Lock automatically when you leave the app", style = MaterialTheme.typography.titleMedium)
            LockTimeout.entries.forEach { option ->
                Row(
                    Modifier.selectable(selected = timeout == option, role = Role.RadioButton, onClick = {
                        timeout = option
                        preferences.lockTimeout = option
                    }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = timeout == option, onClick = null)
                    Text(option.label)
                }
            }
            HorizontalDivider()
            // ---- Encryption strength (Feature 4)
            var kdf by remember { mutableStateOf(preferences.kdfProfile) }
            Text("Encryption strength", style = MaterialTheme.typography.titleMedium)
            KdfProfile.entries.forEach { option ->
                Row(
                    Modifier.selectable(selected = kdf == option, role = Role.RadioButton, onClick = { kdf = option; preferences.kdfProfile = option }),
                    verticalAlignment = Alignment.CenterVertically,
                ) { RadioButton(selected = kdf == option, onClick = null); Text(option.label) }
            }
            Text(
                "Maximum makes unlocking a little slower, but makes your password much harder to crack. New or changed passwords use it. " +
                    "To upgrade your current vault now, change your master password above (you can keep the same password).",
                style = MaterialTheme.typography.bodySmall,
            )
            HorizontalDivider()
            // ---- Erase after too many wrong attempts (Feature 3, opt-in)
            var wipe by remember { mutableIntStateOf(preferences.wipeAfterFailures) }
            Text("Erase the vault after too many wrong passwords", style = MaterialTheme.typography.titleMedium)
            Text(
                "Strong protection for a lost or stolen phone. But if you forget your password and have no backup, your accounts are gone for good.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
            )
            if (preferences.lastBackupAt == 0L && wipe == 0) {
                Text("Make a backup (in Backup & restore) before turning this on.", style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WIPE_OPTIONS.forEach { n ->
                    FilterChip(
                        selected = wipe == n,
                        onClick = { wipe = n; preferences.wipeAfterFailures = n },
                        label = { Text(if (n == 0) "Off" else "$n tries") },
                    )
                }
            }
            HorizontalDivider()
            Button(onClick = controller::lock) { Text("Lock now") }
            Text(
                "There is no password recovery and no back door. If you forget your master password, only a backup (with its own password) can bring your accounts back.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = onBack) { Text("Back") }
        }
    }
}
