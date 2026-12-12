package app.projectvault.android.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType

/**
 * Master-password input: masked, password keyboard (no learning/suggestions), copy-out blocked.
 * Its state is plain `remember`/caller-held, never saved state, so it can't be written to disk.
 */
@Composable
fun PasswordField(state: TextFieldState, label: String, tag: String, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            // Several password fields can be on one screen, so say which one this button belongs to.
            val spoken = "${if (visible) "Hide" else "Show"} ${label.replaceFirstChar { it.lowercase() }}"
            TextButton(onClick = { visible = !visible }, modifier = Modifier.semantics { contentDescription = spoken }) { Text(if (visible) "Hide" else "Show") }
        },
        modifier = modifier.fillMaxWidth().testTag(tag),
    )
}
