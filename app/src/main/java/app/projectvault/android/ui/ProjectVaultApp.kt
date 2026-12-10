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

/**
 * Top level: setup, unlock screen, or the app. When the vault locks, the whole unlocked UI
 * (including any screen state) leaves composition, so nothing sensitive lingers on screen.
 */
@Composable
fun ProjectVaultApp(container: AppContainer) {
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
