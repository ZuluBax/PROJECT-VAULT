package app.projectvault.android.feature.accounts

import app.projectvault.android.ui.components.screenHeading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun AddAccountScreen(onScanQr: () -> Unit, onManualEntry: () -> Unit, onImport: () -> Unit, onBack: () -> Unit) {
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Add account", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            Text("Most websites show a QR code when you turn on two-factor authentication. If you can't scan it, look for an option such as \"Enter a setup key\" and type the key in here.")
            Button(onClick = onScanQr, modifier = Modifier.fillMaxWidth()) { Text("Scan QR code") }
            OutlinedButton(onClick = onManualEntry, modifier = Modifier.fillMaxWidth()) { Text("Enter setup key manually") }
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import from another app") }
            TextButton(onClick = onBack) { Text("Cancel") }
        }
    }
}
