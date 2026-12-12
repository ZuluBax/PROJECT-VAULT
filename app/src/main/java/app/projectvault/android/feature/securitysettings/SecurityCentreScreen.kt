package app.projectvault.android.feature.securitysettings

import app.projectvault.android.ui.components.screenHeading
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
            Text("Security", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            Button(onClick = onReport, modifier = Modifier.testTag("open-report")) { Text("Security report") }
            Button(onClick = onBackupRestore, modifier = Modifier.testTag("open-backup")) { Text("Backup & restore") }
            HorizontalDivider()

            // ---- Biometric unlock
            Text("Fingerprint or face unlock", style = MaterialTheme.typography.titleMedium)
            when {
                !strongBiometricsAvailable(context) && !biometricOn ->
                    Text("Not available. First add a fingerprint in your phone's Settings. (Face unlock works only on phones with secure face recognition.)")
                biometricOn -> {
                    val key = controller.biometricKeyDescription()
                    // Spec §11: don't assume every phone has secure key hardware. Say what this one has.
                    val where = when {
                        key == null -> "On. Project Vault couldn't check where the unlock key is stored."
                        key.strongBox == true -> "On. The unlock key is kept in your phone's dedicated security chip and only works with your fingerprint or face."
                        key.inSecureHardware -> "On. The unlock key is kept in your phone's secure hardware and only works with your fingerprint or face."
                        else -> "On, but this phone has no secure hardware for the key, so it's stored in software. This is less secure than on most phones. Your master password is still fully protected."
                    }
                    Text(where)
                    OutlinedButton(onClick = {
                        scope.launch { controller.disableBiometric(); biometricOn = false; bioMessage = "Fingerprint unlock is now off." }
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
                            if (cipher == null) { bioMessage = "Fingerprint unlock couldn't be set up on this phone."; return@launch }
                            showBiometricPrompt(
                                context.findFragmentActivity(), "Turn on fingerprint unlock", "Confirm it's you", cipher,
                                onSuccess = { authorised ->
                                    scope.launch {
                                        biometricOn = controller.finishBiometricEnrolment(authorised)
                                        askPasswordForBio = false
                                        bioMessage = if (biometricOn) "Fingerprint unlock is on." else "Fingerprint unlock couldn't be turned on. Please try again."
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
            PasswordField(confirm, "Confirm new password", "change-confirm-password")
            pwMessage?.let { Text(it) }
            Button(enabled = !working, onClick = {
                if (newPw.text.toString() != confirm.text.toString()) { pwMessage = "The new passwords don't match."; return@Button }
                working = true
                scope.launch {
                    val outcome = controller.changePassword(current.text, newPw.text)
                    working = false
                    if (outcome == AuthOutcome.Success) {
                        current.clearText(); newPw.clearText(); confirm.clearText()
                        pwMessage = "Your master password has been changed. All your accounts are still here."
                    } else {
                        pwMessage = outcome.message()
                    }
                }
            }) { Text("Change password") }
            HorizontalDivider()

            // ---- Auto-lock
            Text("Auto-lock", style = MaterialTheme.typography.titleMedium)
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
                "Maximum takes a little longer to unlock but makes your password much harder to crack. It applies the next time you set a master password. " +
                    "To apply it now, use Change master password above. You can enter your current password as the new one.",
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
                "Your master password can't be recovered or reset. If you forget it, the only way to get your accounts back is from a backup, using that backup's password.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = onBack) { Text("Back") }
        }
    }
}
