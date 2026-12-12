package app.projectvault.android.feature.dashboard

import androidx.compose.ui.semantics.clearAndSetSemantics
import app.projectvault.android.ui.components.screenHeading
import app.projectvault.android.ui.components.announceWhenShown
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.projectvault.android.data.AccountRepository
import app.projectvault.android.totp.Totp
import app.projectvault.android.totp.TotpCodeCache
import app.projectvault.android.ui.components.AccountAvatar
import app.projectvault.android.vault.Account
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which code is showing, and since when. Only one at a time (spec §2.1). */
private data class Reveal(val accountId: String, val sinceEpochSeconds: Long)

/**
 * Spec §9 screen 3. Codes are hidden by default, revealed one at a time, hidden again after the
 * chosen time or when the app goes to the background.
 */
@Composable
fun DashboardScreen(
    repository: AccountRepository,
    clock: () -> Long,
    revealSeconds: Int,
    onCopy: (String) -> String,
    onAddAccount: () -> Unit,
    onManage: (String) -> Unit,
    onSecurityCentre: () -> Unit,
    onSettings: () -> Unit,
    onLock: () -> Unit,
    showBackupReminder: Boolean,
    onBackupRestore: () -> Unit,
    notice: String? = null,
    onDismissNotice: () -> Unit = {},
) {
    val accounts by repository.accounts.collectAsStateWithLifecycle()
    // Plain remember (not rememberSaveable): which code is shown must never be restored later.
    var reveal by remember { mutableStateOf<Reveal?>(null) }
    var query by remember { mutableStateOf("") }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { reveal = null }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(reveal) {
        while (true) {
            val r = reveal ?: break
            now = clock()
            if (now - r.sinceEpochSeconds >= revealSeconds) { reveal = null; break }
            delay(1_000 - System.currentTimeMillis() % 1_000) // tick on the second boundary
        }
    }

    val shown = filterAccounts(accounts, query)
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Accounts", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).screenHeading())
                TextButton(onClick = onLock) { Text("Lock") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddAccount) { Text("Add account") }
                OutlinedButton(onClick = onSecurityCentre) { Text("Security") }
                OutlinedButton(onClick = onSettings) { Text("Settings") }
            }
            if (notice != null) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(notice, Modifier.weight(1f).testTag("notice"), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onDismissNotice) { Text("OK") }
                    }
                }
            }
            if (showBackupReminder && accounts.isNotEmpty()) {
                // Spec §7.3: there is no recovery without a backup, so nudge until one exists.
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("No backup yet. If you lose this phone, you'll lose these accounts too.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onBackupRestore) { Text("Back up") }
                    }
                }
            }
            if (accounts.isEmpty()) {
                Text("No accounts yet. Tap Add account to scan a QR code or enter a setup key.", style = MaterialTheme.typography.bodyMedium)
            } else {
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(100) },
                    label = { Text("Search") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("search"),
                )
                if (shown.isEmpty()) Text("No accounts match \"$query\".")
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { account ->
                    val revealed = reveal?.accountId == account.id
                    AccountRow(
                        account = account,
                        revealed = revealed,
                        now = now,
                        secondsVisibleLeft = reveal?.let { revealSeconds - (now - it.sinceEpochSeconds) } ?: 0,
                        onToggle = {
                            now = clock()
                            reveal = if (revealed) null else Reveal(account.id, now)
                        },
                        onCopy = { code ->
                            val clearIn = onCopy(code)
                            scope.launch { snackbar.showSnackbar("Code copied. $clearIn") }
                        },
                        onManage = { onManage(account.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountRow(
    account: Account,
    revealed: Boolean,
    now: Long,
    secondsVisibleLeft: Long,
    onToggle: () -> Unit,
    onCopy: (String) -> Unit,
    onManage: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccountAvatar(account.displayTitle, account.colour)
                Column(Modifier.weight(1f)) {
                    Text(account.displayTitle, style = MaterialTheme.typography.titleMedium)
                    if (account.issuer.isNotEmpty() && account.accountName.isNotEmpty()) {
                        Text(account.accountName, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = onManage, modifier = Modifier.semantics { contentDescription = "Manage ${account.displayTitle}" }) { Text("Manage") }
            }
            if (revealed) {
                RevealedCode(account, now, secondsVisibleLeft, onCopy)
            } else {
                Text(
                    "••• •••",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { contentDescription = "Code hidden" },
                )
            }
            Row {
                TextButton(
                    onClick = onToggle,
                    modifier = Modifier.semantics { contentDescription = "${if (revealed) "Hide code" else "Show code"} for ${account.displayTitle}" },
                ) { Text(if (revealed) "Hide" else "Show code") }
            }
        }
    }
}

@Composable
private fun RevealedCode(account: Account, now: Long, secondsVisibleLeft: Long, onCopy: (String) -> Unit) {
    val period = account.totp.periodSeconds
    // Generate only when the time-step changes (pentest hygiene): avoids copying the secret every tick.
    val cache = remember(account.id) { TotpCodeCache() }
    val counter = Totp.counterAt(now.coerceAtLeast(0), period)
    val code = remember(account.id, counter) { runCatching { cache.codeAt(account.totp, now) }.getOrNull() }
    if (code == null) {
        Text("Can't show a code. Check that your phone's date and time are correct.", color = MaterialTheme.colorScheme.error, modifier = Modifier.announceWhenShown())
        return
    }
    val remaining = Totp.secondsRemaining(now, period)
    val grouped = code.chunked(if (code.length == 8) 4 else 3).joinToString(" ")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            grouped,
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f).semantics {
                // Screen readers read digits one by one and announce changes.
                contentDescription = "Code ${code.toList().joinToString(" ")}"
                liveRegion = LiveRegionMode.Polite
            },
        )
        OutlinedButton(
            onClick = { onCopy(code) },
            modifier = Modifier.semantics { contentDescription = "Copy code for ${account.displayTitle}" },
        ) { Text("Copy") }
    }
    LinearProgressIndicator(
        progress = { remaining / period.toFloat() },
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {}, // the text below says the same, so read it once
    )
    val hidesIn = secondsVisibleLeft.coerceAtLeast(0)
    Text(
        "Changes in $remaining s · hides in $hidesIn s",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.semantics { contentDescription = "Changes in ${spokenSeconds(remaining.toLong())}. Hides in ${spokenSeconds(hidesIn)}." },
    )
}

private fun spokenSeconds(n: Long) = if (n == 1L) "1 second" else "$n seconds"
