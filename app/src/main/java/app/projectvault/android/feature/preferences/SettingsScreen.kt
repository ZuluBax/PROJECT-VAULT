package app.projectvault.android.feature.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.projectvault.android.data.AppPreferences
import app.projectvault.android.data.CLIPBOARD_SECONDS_OPTIONS
import app.projectvault.android.data.LockTimeout
import app.projectvault.android.data.REVEAL_SECONDS_OPTIONS
import app.projectvault.android.data.ThemeMode

/** Spec §9 screen 7. */
@Composable
fun SettingsScreen(preferences: AppPreferences, onBack: () -> Unit) {
    val theme by preferences.themeMode.collectAsStateWithLifecycle()
    var reveal by remember { mutableIntStateOf(preferences.revealSeconds) }
    var clipboard by remember { mutableIntStateOf(preferences.clipboardClearSeconds) }
    var timeout by remember { mutableStateOf(preferences.lockTimeout) }
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?" }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Section("Appearance")
            Choices(ThemeMode.entries, theme, { it.label }) { preferences.setThemeMode(it) }
            Section("Show a code for")
            Choices(REVEAL_SECONDS_OPTIONS, reveal, { "$it seconds" }) { reveal = it; preferences.revealSeconds = it }
            Section("Clear copied codes from the clipboard after")
            Choices(CLIPBOARD_SECONDS_OPTIONS, clipboard, { "$it seconds" }) { clipboard = it; preferences.clipboardClearSeconds = it }
            Section("Lock automatically when you leave the app")
            Choices(LockTimeout.entries, timeout, { it.label }) { timeout = it; preferences.lockTimeout = it }
            HorizontalDivider()
            Section("About")
            Text("Project Vault $version")
            Text("An offline authenticator: no internet access, no accounts, no ads, no tracking.")
            Text("Open-source (MIT licence). Source code and security documents: github.com/ZuluBax/PROJECT-VAULT", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.selectableGroup()) {
        options.forEach { option ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = option == selected, role = Role.RadioButton, onClick = { onSelect(option) }).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = option == selected, onClick = null)
                Text(label(option), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}
