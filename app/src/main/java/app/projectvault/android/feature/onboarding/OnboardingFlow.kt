package app.projectvault.android.feature.onboarding

import app.projectvault.android.ui.components.announceWhenShown
import app.projectvault.android.ui.components.screenHeading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.projectvault.android.data.AuthOutcome
import app.projectvault.android.data.VaultController
import app.projectvault.android.security.findFragmentActivity
import app.projectvault.android.security.showBiometricPrompt
import app.projectvault.android.security.strongBiometricsAvailable
import app.projectvault.android.ui.components.PasswordField
import app.projectvault.android.ui.components.PasswordStrengthMeter
import app.projectvault.android.vault.PasswordStrength
import app.projectvault.android.ui.components.message
import app.projectvault.android.vault.PasswordPolicy
import kotlinx.coroutines.launch

private enum class Step { WELCOME, PASSWORD, WARNING, BIOMETRIC }

/** Spec §9 screen 1: welcome, security explanation, master password, recovery warning, biometric offer. */
@Composable
fun OnboardingFlow(controller: VaultController, onCreationStarted: () -> Unit, onFinished: () -> Unit) {
    var step by remember { mutableStateOf(Step.WELCOME) }
    val password = remember { TextFieldState() }
    val confirm = remember { TextFieldState() }
    var error by remember { mutableStateOf<String?>(null) }
    var understood by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                Step.WELCOME -> {
                    Text("Welcome", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
                    Text("Project Vault keeps your two-factor codes on this phone only, encrypted with a master password you choose.")
                    Text("• No account, no cloud, no ads, no tracking. The app has no internet access at all.")
                    Text("• Your codes are hidden until you choose to show one.")
                    Text("• Only you can unlock it. There's no back door, not even for the developer.")
                    Text("Moving from another phone? Create a new master password here, then restore your backup from Security → Backup & restore.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { step = Step.PASSWORD }) { Text("Continue") }
                }
                Step.PASSWORD -> {
                    Text("Create your master password", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
                    Text("At least ${PasswordPolicy.MIN_LENGTH} characters. A short sentence or a few random words are strong and easier to remember than symbols.")
                    PasswordField(password, "Master password", "new-password")
                    PasswordStrengthMeter(password.text)
                    PasswordField(confirm, "Confirm password", "confirm-password")
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.announceWhenShown()) }
                    Button(onClick = {
                        val p = password.text.toString()
                        error = when {
                            p.codePointCount(0, p.length) < PasswordPolicy.MIN_LENGTH -> "Use at least ${PasswordPolicy.MIN_LENGTH} characters."
                            PasswordStrength.evaluate(p).blocked -> PasswordStrength.evaluate(p).reasons.firstOrNull() ?: "Choose a stronger password."
                            p != confirm.text.toString() -> "The two passwords don't match."
                            else -> null
                        }
                        if (error == null) step = Step.WARNING
                    }, modifier = Modifier.testTag("password-continue")) { Text("Continue") }
                }
                Step.WARNING -> {
                    Text("Before you start", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
                    Text("If you forget your master password, nobody can open your vault, not even you or the developer. That's what keeps it safe.")
                    Text("Protect yourself: once you've added accounts, make an encrypted backup (Security → Backup & restore), and keep your websites' recovery codes somewhere safe.")
                    // The whole row (box and label) toggles, as on most forms: a bigger target, one spoken control.
                    Row(
                        Modifier.fillMaxWidth().toggleable(value = understood, role = Role.Checkbox, onValueChange = { understood = it }).testTag("understood"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = understood, onCheckedChange = null)
                        Text("I understand that my master password can't be recovered.")
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.announceWhenShown()) }
                    if (working) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator()
                            Text("Creating your encrypted vault…")
                        }
                    } else {
                        Button(enabled = understood, onClick = {
                            working = true
                            error = null
                            onCreationStarted()
                            scope.launch {
                                val outcome = controller.create(password.text)
                                password.clearText()
                                confirm.clearText()
                                working = false
                                if (outcome == AuthOutcome.Success) {
                                    if (strongBiometricsAvailable(context)) step = Step.BIOMETRIC else onFinished()
                                } else {
                                    error = outcome.message()
                                }
                            }
                        }, modifier = Modifier.testTag("create-vault")) { Text("Create vault") }
                    }
                }
                Step.BIOMETRIC -> {
                    Text("Unlock with fingerprint?", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
                    Text("Your fingerprint or face can unlock the vault, using a key locked inside your phone's security chip. Your master password always works too, and you can change this later in Security.")
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.announceWhenShown()) }
                    Button(onClick = {
                        val cipher = controller.startBiometricEnrolment()
                        if (cipher == null) { error = "Fingerprint unlock couldn't be set up on this phone."; return@Button }
                        showBiometricPrompt(
                            context.findFragmentActivity(), "Turn on fingerprint unlock", "Confirm it's you", cipher,
                            onSuccess = { authorised -> scope.launch { if (controller.finishBiometricEnrolment(authorised)) onFinished() else error = "Fingerprint unlock couldn't be turned on. Please try again." } },
                            onError = { msg -> if (msg != null) error = msg },
                        )
                    }) { Text("Turn on") }
                    OutlinedButton(onClick = onFinished, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
                }
            }
        }
    }
}
