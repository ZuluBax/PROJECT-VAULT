package app.projectvault.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.lifecycle.viewmodel.compose.viewModel
import app.projectvault.android.AppContainer
import app.projectvault.android.feature.securitysettings.SecurityCentreScreen
import app.projectvault.android.feature.accounts.AddAccountScreen
import app.projectvault.android.feature.accounts.ManualEntryScreen
import app.projectvault.android.feature.accounts.ManualEntryViewModel
import app.projectvault.android.feature.dashboard.DashboardScreen
import app.projectvault.android.feature.qrscanner.QrScannerScreen

/**
 * Navigation inside the unlocked app. Remaining placeholders say which phase fills them in.
 */
@Composable
fun ProjectVaultNavHost(container: AppContainer) {
    val nav = rememberNavController()
    val backToDashboard: () -> Unit = { nav.popBackStack(Destination.Dashboard, inclusive = false) }
    NavHost(navController = nav, startDestination = Destination.Dashboard) {
        composable<Destination.Dashboard> {
            DashboardScreen(
                repository = container.vault,
                clock = container.clock,
                onAddAccount = { nav.navigate(Destination.AddAccount) },
                onSecurityCentre = { nav.navigate(Destination.SecurityCentre) },
                onSettings = { nav.navigate(Destination.Settings) },
                onLock = container.vault::lock,
            )
        }
        composable<Destination.AddAccount> {
            AddAccountScreen(
                onScanQr = { nav.navigate(Destination.ScanQr) },
                onManualEntry = { nav.navigate(Destination.ManualEntry) },
                onBack = { nav.popBackStack() },
            )
        }
        composable<Destination.ManualEntry> {
            val vm = viewModel { ManualEntryViewModel(container.vault) }
            ManualEntryScreen(vm, onSaved = backToDashboard, onBack = { nav.popBackStack() })
        }
        composable<Destination.ScanQr> {
            QrScannerScreen(
                repository = container.vault,
                onSaved = backToDashboard,
                onManualEntry = { nav.navigate(Destination.ManualEntry) { popUpTo(Destination.AddAccount) } },
                onBack = { nav.popBackStack() },
            )
        }
        composable<Destination.AccountDetail> { entry ->
            val route = entry.toRoute<Destination.AccountDetail>()
            PlaceholderScreen("Account ${route.accountId}", "Edit and delete: Phase 5", "Back" to { nav.popBackStack() })
        }
        composable<Destination.SecurityCentre> {
            SecurityCentreScreen(container.vault, container.preferences, onBack = { nav.popBackStack() })
        }
        composable<Destination.Settings> {
            PlaceholderScreen("Settings", "Theme, lock timeout, reveal time: Phase 5", "Back" to { nav.popBackStack() })
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, note: String, vararg actions: Pair<String, () -> Unit>) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Text(note, style = MaterialTheme.typography.bodyMedium)
            actions.forEach { (label, onClick) -> Button(onClick = onClick) { Text(label) } }
        }
    }
}
