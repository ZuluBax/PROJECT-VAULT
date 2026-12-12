package app.projectvault.android.feature.accounts

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.projectvault.android.ui.components.announceWhenShown
import app.projectvault.android.ui.components.screenHeading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningError

@Composable
fun ManualEntryScreen(viewModel: ManualEntryViewModel, onSaved: () -> Unit, onBack: () -> Unit) {
    val preview = viewModel.preview
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Enter setup key", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            if (preview != null) {
                AccountPreviewCard(preview, onSave = { viewModel.save(onSaved) }, onCancel = viewModel::editAgain)
                return@Column
            }
            val errors = viewModel.errors
            OutlinedTextField(
                value = viewModel.issuer, onValueChange = { viewModel.issuer = it },
                label = { Text("Service (for example, Example Co)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("issuer"),
            )
            OutlinedTextField(
                value = viewModel.accountName, onValueChange = { viewModel.accountName = it },
                label = { Text("Account (for example, your email)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("account"),
            )
            NameErrors(errors)
            SecretField(viewModel.secret)
            ErrorText(errors.filter { it.name.startsWith("SECRET_") })

            Text("Advanced settings (only change these if the website tells you to)", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OtpAlgorithm.entries.forEach { alg ->
                    FilterChip(selected = viewModel.algorithm == alg, onClick = { viewModel.algorithm = alg }, label = { Text(alg.uriName) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(6, 8).forEach { d ->
                    FilterChip(selected = viewModel.digits == d, onClick = { viewModel.digits = d }, label = { Text("$d digits") })
                }
            }
            OutlinedTextField(
                value = viewModel.periodText, onValueChange = { viewModel.periodText = it.filter(Char::isDigit).take(3) },
                label = { Text("Seconds per code") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            ErrorText(errors.filter { it == ProvisioningError.PERIOD_UNSUPPORTED || it == ProvisioningError.DIGITS_UNSUPPORTED })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = viewModel::check, modifier = Modifier.testTag("check")) { Text("Continue") }
                TextButton(onClick = onBack) { Text("Cancel") }
            }
        }
    }
}

/**
 * The secret is masked by default and typed with a password keyboard with autocorrect off, so the
 * keyboard app doesn't learn it or offer it as a suggestion later. The secure field also blocks
 * copying the text back out.
 */
@Composable
private fun SecretField(state: TextFieldState) {
    var visible by remember { mutableStateOf(false) }
    OutlinedSecureTextField(
        state = state,
        label = { Text("Setup key") },
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            capitalization = KeyboardCapitalization.Characters,
        ),
        trailingIcon = {
            TextButton(
                onClick = { visible = !visible },
                modifier = Modifier.semantics { contentDescription = if (visible) "Hide setup key" else "Show setup key" },
            ) { Text(if (visible) "Hide" else "Show") }
        },
        modifier = Modifier.fillMaxWidth().testTag("secret"),
    )
}

@Composable
private fun NameErrors(errors: List<ProvisioningError>) = ErrorText(
    errors.filter {
        it in setOf(ProvisioningError.NAME_MISSING, ProvisioningError.ISSUER_TOO_LONG, ProvisioningError.ACCOUNT_TOO_LONG, ProvisioningError.NAME_HAS_HIDDEN_CHARACTERS)
    },
)

@Composable
private fun ErrorText(errors: List<ProvisioningError>) {
    errors.forEach { Text(it.userMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.announceWhenShown()) }
}
