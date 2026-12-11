package app.projectvault.android.feature.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.projectvault.android.totp.ProvisioningData

/**
 * Shown before anything is saved (spec §6: "display an account preview before saving"), so the
 * user can check the service name matches what they expected. The secret itself is never shown.
 */
@Composable
fun AccountPreviewCard(data: ProvisioningData, onSave: () -> Unit, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Check the details before saving", style = MaterialTheme.typography.titleMedium)
            PreviewLine("Service", data.issuer.ifEmpty { "(none)" })
            PreviewLine("Account", data.accountName.ifEmpty { "(none)" })
            PreviewLine("Code length", "${data.parameters.digits} digits")
            PreviewLine("Changes every", "${data.parameters.periodSeconds} seconds")
            PreviewLine("Algorithm", data.parameters.algorithm.uriName)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSave) { Text("Save account") }
                OutlinedButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun PreviewLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyLarge)
    }
}
