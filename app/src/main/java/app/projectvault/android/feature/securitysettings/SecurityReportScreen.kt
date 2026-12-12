package app.projectvault.android.feature.securitysettings

import app.projectvault.android.ui.components.screenHeading
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.projectvault.android.AppContainer
import app.projectvault.android.security.IntegrityGate
import app.projectvault.android.security.ReportItem
import app.projectvault.android.security.SecurityReport
import app.projectvault.android.security.findFragmentActivity
import java.io.File

/** "Security report card": live checks of how Project Vault is set up on this phone, in plain English. */
@Composable
fun SecurityReportScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val integrity by container.integrity.state.collectAsStateWithLifecycle()
    val accounts by container.vault.accounts.collectAsStateWithLifecycle()
    val items = remember(integrity, accounts) {
        val pm = context.packageManager
        val perms = runCatching { pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.toList() }.getOrNull() ?: emptyList()
        val allowBackup = context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0
        val secure = runCatching { context.findFragmentActivity().window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }.getOrDefault(false)
        val vaultFile = File(container.vaultDirectory, "vault.pv")
        val now = System.currentTimeMillis() / 1000
        listOf(
            SecurityReport.integrity((integrity as? IntegrityGate.State.Done)?.verdict),
            SecurityReport.internet(perms),
            SecurityReport.androidBackup(allowBackup),
            SecurityReport.screenshots(secure),
            SecurityReport.vault(container.vault.passwordProtection),
            SecurityReport.biometric(container.vault.biometricEnabled, container.vault.biometricKeyDescription()),
            SecurityReport.backup(accounts.size, container.preferences.lastBackupAt, if (vaultFile.isFile) vaultFile.lastModified() / 1000 else 0, now),
            SecurityReport.autoLock(container.preferences.lockTimeout),
        )
    }
    val good = items.count { it.level == ReportItem.Level.GOOD }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Security report", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            Text("$good of ${items.size} checks look good", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("report-summary"))
            items.forEach { item ->
                val (mark, word) = when (item.level) {
                    ReportItem.Level.GOOD -> "✓" to "Good"
                    ReportItem.Level.ADVICE -> "!" to "Advice"
                    ReportItem.Level.WARNING -> "✗" to "Warning"
                }
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp).semantics(mergeDescendants = true) { contentDescription = "$word: ${item.title}. ${item.detail}" }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(mark, style = MaterialTheme.typography.titleLarge,
                            color = when (item.level) { ReportItem.Level.GOOD -> MaterialTheme.colorScheme.primary; ReportItem.Level.ADVICE -> MaterialTheme.colorScheme.onSurface; ReportItem.Level.WARNING -> MaterialTheme.colorScheme.error })
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall)
                            Text(item.detail, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Text(
                "These checks describe how Project Vault is set up on this phone right now. They can't detect everything: for example, malware that already has root access could hide from them.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = onBack) { Text("Back") }
        }
    }
}
