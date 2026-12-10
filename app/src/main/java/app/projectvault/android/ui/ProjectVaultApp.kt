package app.projectvault.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.projectvault.android.AppContainer
import app.projectvault.android.data.VaultState
import app.projectvault.android.feature.authentication.UnlockScreen
import app.projectvault.android.feature.onboarding.OnboardingFlow
import app.projectvault.android.feature.authentication.BlockedScreen
import app.projectvault.android.keystore.IntegrityVerdict
import app.projectvault.android.security.IntegrityGate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Top level: setup, unlock screen, or the app. When the vault locks, the whole unlocked UI
 * (including any screen state) leaves composition, so nothing sensitive lingers on screen.
 */
@Composable
fun ProjectVaultApp(container: AppContainer) {
    val integrity by container.integrity.state.collectAsStateWithLifecycle()
    val check = integrity
    if (check !is IntegrityGate.State.Done) {
        Scaffold { padding -> Text("Checking this phone's security…", Modifier.padding(padding).padding(24.dp)) }
        return
    }
    val verdict = check.verdict
    if (verdict is IntegrityVerdict.Untrusted && container.integrity.enforce) {
        BlockedScreen(verdict.reason, onCheckAgain = container.integrity::check)
        return
    }
    Column {
        if (verdict is IntegrityVerdict.Untrusted) {
            // Debug builds only: say plainly what the release app would do.
            Text(
                "Debug build: this device failed the security check (${verdict.reason}). The release app would refuse to open here.",
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).statusBarsPadding().padding(8.dp).testTag("integrity-warning"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Box(Modifier.weight(1f)) { UnlockedOrLocked(container) }
    }
}

@Composable
private fun UnlockedOrLocked(container: AppContainer) {
    val state by container.vault.state.collectAsStateWithLifecycle()
    // Keeps setup on screen for its last step (biometric offer) after the vault already exists.
    var finishingSetup by remember { mutableStateOf(false) }

    val current = state
    when {
        current is VaultState.NoVault || (finishingSetup && current is VaultState.Unlocked) ->
            OnboardingFlow(container.vault, onCreationStarted = { finishingSetup = true }, onFinished = { finishingSetup = false })
        current is VaultState.Locked -> UnlockScreen(container.vault, current)
        else -> ProjectVaultNavHost(container)
    }
}
