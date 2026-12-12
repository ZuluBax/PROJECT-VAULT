package app.projectvault.android.feature.accounts

import app.projectvault.android.ui.components.announceWhenShown
import app.projectvault.android.ui.components.screenHeading
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.projectvault.android.data.VaultController
import app.projectvault.android.totp.ProvisioningValidator
import app.projectvault.android.ui.components.AccountAvatar
import app.projectvault.android.vault.Account
import kotlinx.coroutines.launch

private val COLOUR_NAMES = listOf("Blue", "Green", "Red", "Purple", "Amber", "Teal", "Pink", "Slate")

/** Spec §9 screen 5: edit, display settings, order, delete (with confirmation). The secret can't be changed. */
@Composable
fun AccountDetailScreen(controller: VaultController, accountId: String, onBack: () -> Unit) {
    val accounts by controller.accounts.collectAsStateWithLifecycle()
    val index = accounts.indexOfFirst { it.id == accountId }
    val account = accounts.getOrNull(index)
    if (account == null) {
        // Deleted (or never existed): leave exactly once, outside of drawing. Calling navigation
        // during composition, plus the delete handler also going back, used to pop two screens.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val scope = rememberCoroutineScope()
    var issuer by remember(accountId) { mutableStateOf(account.issuer) }
    var name by remember(accountId) { mutableStateOf(account.accountName) }
    var colour by remember(accountId) { mutableIntStateOf(account.colour) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Manage account", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            OutlinedTextField(issuer, { issuer = it }, label = { Text("Service") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("edit-issuer"))
            OutlinedTextField(name, { name = it }, label = { Text("Account") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("edit-account"))
            Text("Icon colour", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(Account.COLOUR_COUNT) { c ->
                    val selected = c == colour
                    AccountAvatar(
                        issuer.ifEmpty { name },
                        c,
                        Modifier
                            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { colour = c })
                            .semantics { contentDescription = "${COLOUR_NAMES[c]}${if (selected) ", selected" else ""}" }
                            .size(40.dp),
                    )
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.announceWhenShown()) }
            Button(onClick = {
                val errors = ProvisioningValidator.nameErrors(issuer.trim(), name.trim())
                if (errors.isNotEmpty()) { message = errors.first().userMessage; return@Button }
                scope.launch { controller.updateAccount(accountId, issuer, name, colour); onBack() }
            }, modifier = Modifier.testTag("save-account")) { Text("Save changes") }

            HorizontalDivider()
            Text("Position in list (${index + 1} of ${accounts.size})", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = index > 0, onClick = { scope.launch { controller.moveAccount(accountId, index - 1) } }) { Text("Move up") }
                OutlinedButton(enabled = index < accounts.size - 1, onClick = { scope.launch { controller.moveAccount(accountId, index + 1) } }) { Text("Move down") }
            }

            HorizontalDivider()
            Button(
                onClick = { confirmDelete = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.testTag("delete-account"),
            ) { Text("Delete account") }
            TextButton(onClick = onBack) { Text("Back") }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${account.displayTitle}?") },
            text = {
                Text(
                    "This removes its codes from Project Vault and can't be undone. Before deleting it, turn off " +
                        "two-factor authentication on that website, or make sure you have another way to sign in. Otherwise you could be locked out.",
                )
            },
            confirmButton = {
                // No onBack() here: once the account is gone, the null-account check above navigates back.
                TextButton(onClick = { confirmDelete = false; scope.launch { controller.deleteAccount(accountId) } }, modifier = Modifier.testTag("confirm-delete")) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep account") } },
        )
    }
}
