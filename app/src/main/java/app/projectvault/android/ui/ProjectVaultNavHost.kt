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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import app.projectvault.android.ProjectVaultApplication
import app.projectvault.android.feature.accounts.AddAccountScreen
import app.projectvault.android.feature.accounts.ManualEntryScreen
import app.projectvault.android.feature.accounts.ManualEntryViewModel
import app.projectvault.android.feature.dashboard.DashboardScreen
import app.projectvault.android.feature.qrscanner.QrScannerScreen

/**
 * Phase 1 navigation skeleton. Each screen is a placeholder that says which phase fills it in;
 * no screen pretends to do security work it does not yet do.
 */
@Composable
fun ProjectVaultNavHost() {
    val nav = rememberNavController()
    val container = (LocalContext.current.applicationContext as ProjectVaultApplication).container
    val backToDashboard: () -> Unit = { nav.popBackStack(Destination.Dashboard, inclusive = false) }
    NavHost(navController = nav, startDestination = Destination.Onboarding) {
        composable<Destination.Onboarding> {
            PlaceholderScreen("Welcome", "Setup and master password: Phase 4", "Continue" to { nav.navigate(Destination.Unlock) })
        }
        composable<Destination.Unlock> {
            PlaceholderScreen(
                "Unlock", "Password and biometric unlock: Phase 4",
                "Open vault (placeholder)" to {
                    nav.navigate(Destination.Dashboard) { popUpTo(Destination.Onboarding) { inclusive = true } }
                },
            )
        }
        composable<Destination.Dashboard> {
            DashboardScreen(
                repository = container.accounts,
                clock = container.clock,
                onAddAccount = { nav.navigate(Destination.AddAccount) },
                onSecurityCentre = { nav.navigate(Destination.SecurityCentre) },
                onSettings = { nav.navigate(Destination.Settings) },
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
            val vm = viewModel { ManualEntryViewModel(container.accounts) }
            ManualEntryScreen(vm, onSaved = backToDashboard, onBack = { nav.popBackStack() })
        }
        composable<Destination.ScanQr> {
            QrScannerScreen(
                repository = container.accounts,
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
            PlaceholderScreen("Security centre", "Password, biometrics, lock, backups: Phases 4 and 6", "Back" to { nav.popBackStack() })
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
