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
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.projectvault.android.AppContainer
import app.projectvault.android.feature.securitysettings.BackupRestoreScreen
import app.projectvault.android.feature.securitysettings.SecurityCentreScreen
import app.projectvault.android.feature.securitysettings.SecurityReportScreen
import app.projectvault.android.feature.accounts.AccountDetailScreen
import app.projectvault.android.feature.accounts.AddAccountScreen
import app.projectvault.android.feature.preferences.SettingsScreen
import app.projectvault.android.feature.importing.ImportScreen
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
            val notice by container.vault.notice.collectAsStateWithLifecycle()
            DashboardScreen(
                notice = notice,
                onDismissNotice = container.vault::clearNotice,
                repository = container.vault,
                clock = container.clock,
                revealSeconds = container.preferences.revealSeconds,
                onCopy = { code ->
                    val seconds = container.preferences.clipboardClearSeconds
                    container.clipboard.copy(code, seconds)
                    "It will be cleared from the clipboard in $seconds seconds."
                },
                onAddAccount = { nav.navigate(Destination.AddAccount) },
                onManage = { id -> nav.navigate(Destination.AccountDetail(id)) },
                onSecurityCentre = { nav.navigate(Destination.SecurityCentre) },
                onSettings = { nav.navigate(Destination.Settings) },
                onLock = container.vault::lock,
                showBackupReminder = container.preferences.lastBackupAt == 0L,
                onBackupRestore = { nav.navigate(Destination.BackupRestore) },
            )
        }
        composable<Destination.AddAccount> {
            AddAccountScreen(
                onScanQr = { nav.navigate(Destination.ScanQr) },
                onImport = { nav.navigate(Destination.Import) },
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
            AccountDetailScreen(container.vault, route.accountId, onBack = { nav.popBackStack() })
        }
        composable<Destination.SecurityCentre> {
            SecurityCentreScreen(
                container.vault, container.preferences,
                onBackupRestore = { nav.navigate(Destination.BackupRestore) },
                onReport = { nav.navigate(Destination.SecurityReport) },
                onBack = { nav.popBackStack() },
            )
        }
        composable<Destination.SecurityReport> {
            SecurityReportScreen(container, onBack = { nav.popBackStack() })
        }
        composable<Destination.Import> {
            ImportScreen(
                container.vault,
                onBackup = { nav.navigate(Destination.BackupRestore) { popUpTo(Destination.Dashboard) } },
                onDone = backToDashboard,
            )
        }
        composable<Destination.BackupRestore> {
            BackupRestoreScreen(container.vault, container.preferences, onBack = { nav.popBackStack() })
        }
        composable<Destination.Settings> {
            SettingsScreen(container.preferences, onBack = { nav.popBackStack() })
        }
    }
}
