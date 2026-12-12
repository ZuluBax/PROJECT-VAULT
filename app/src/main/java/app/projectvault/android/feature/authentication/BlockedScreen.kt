package app.projectvault.android.feature.authentication

import app.projectvault.android.ui.components.screenHeading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.projectvault.android.keystore.IntegrityVerdict.Reason

fun Reason.explanation(): String = when (this) {
    Reason.BOOTLOADER_UNLOCKED ->
        "This phone's bootloader is unlocked. That's how phones are usually rooted, and root access can read an app's memory, including your codes."
    Reason.SYSTEM_NOT_VERIFIED ->
        "This phone is running modified or unverified system software, so it can't be trusted to keep your codes private."
    else ->
        "Project Vault couldn't confirm that this phone's software is genuine and unmodified (the phone's security chip didn't provide valid proof)."
}

/** Release builds only. Shows why, keeps everything intact, and offers a re-check. No way into the vault. */
@Composable
fun BlockedScreen(reason: Reason, onCheckAgain: () -> Unit) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Project Vault can't open on this phone", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            Text(reason.explanation())
            Text("Your vault hasn't been deleted. It's still safely encrypted on this phone.", style = MaterialTheme.typography.titleMedium)
            Text("Project Vault will open again once the phone runs its official software with a locked bootloader. You can also restore a backup on another phone.")
            OutlinedButton(onClick = onCheckAgain) { Text("Check again") }
        }
    }
}
