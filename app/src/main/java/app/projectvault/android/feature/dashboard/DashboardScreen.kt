package app.projectvault.android.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.projectvault.android.data.AccountRepository
import app.projectvault.android.totp.Totp
import app.projectvault.android.vault.Account
import kotlinx.coroutines.delay

/**
 * Account list. Codes are hidden by default and revealed one at a time (spec §2.1). Leaving the
 * app hides them all again. Phase 5 adds auto-hide timers, copy and search.
 */
@Composable
fun DashboardScreen(
    repository: AccountRepository,
    clock: () -> Long,
    onAddAccount: () -> Unit,
    onSecurityCentre: () -> Unit,
    onSettings: () -> Unit,
) {
    val accounts by repository.accounts.collectAsStateWithLifecycle()
    // Plain remember (not rememberSaveable): which code is shown must never be restored later.
    var revealedId by remember { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { revealedId = null }

    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(revealedId) {
        while (revealedId != null) {
            now = clock()
            delay(1_000 - System.currentTimeMillis() % 1_000) // tick on the second boundary
        }
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Accounts", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddAccount) { Text("Add account") }
                OutlinedButton(onClick = onSecurityCentre) { Text("Security") }
                OutlinedButton(onClick = onSettings) { Text("Settings") }
            }
            if (accounts.isEmpty()) {
                Text("No accounts yet. Add one by scanning its QR code or typing its secret key.", style = MaterialTheme.typography.bodyMedium)
                Text("Phase 2 preview: accounts are kept in memory only and disappear when the app closes.", style = MaterialTheme.typography.bodySmall)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(accounts, key = { it.id }) { account ->
                    AccountRow(
                        account = account,
                        revealed = account.id == revealedId,
                        now = now,
                        onToggle = {
                            now = clock()
                            revealedId = if (revealedId == account.id) null else account.id
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountRow(account: Account, revealed: Boolean, now: Long, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(account.displayTitle, style = MaterialTheme.typography.titleMedium)
                if (account.issuer.isNotEmpty() && account.accountName.isNotEmpty()) {
                    Text(account.accountName, style = MaterialTheme.typography.bodySmall)
                }
                if (revealed) {
                    RevealedCode(account, now)
                } else {
                    Text(
                        "••• •••",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { contentDescription = "Code hidden" },
                    )
                }
            }
            TextButton(onClick = onToggle) { Text(if (revealed) "Hide" else "Show") }
        }
    }
}

@Composable
private fun RevealedCode(account: Account, now: Long) {
    val period = account.totp.periodSeconds
    val code = runCatching { Totp.generate(account.totp, now) }.getOrNull()
    if (code == null) {
        Text("Can't make a code: check your phone's date and time.", color = MaterialTheme.colorScheme.error)
        return
    }
    val remaining = Totp.secondsRemaining(now, period)
    Text(code.chunked(if (code.length == 8) 4 else 3).joinToString(" "), style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace)
    LinearProgressIndicator(progress = { remaining / period.toFloat() }, modifier = Modifier.fillMaxWidth())
    Text("Changes in $remaining s", style = MaterialTheme.typography.bodySmall)
}
