package app.projectvault.android.feature.securitysettings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.projectvault.android.data.AppPreferences
import app.projectvault.android.data.BackupOutcome
import app.projectvault.android.data.RestoreCheck
import app.projectvault.android.data.VaultController
import app.projectvault.android.ui.components.PasswordField
import app.projectvault.android.ui.components.PasswordStrengthMeter
import app.projectvault.android.vault.PasswordPolicy
import app.projectvault.android.vault.PasswordPolicyException
import app.projectvault.android.vault.VaultBackup
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Spec §7: manual encrypted backups only, through Android's file picker (no storage permission).
 * The app never chooses a cloud location: the user does, and the file is encrypted before it leaves.
 */
@Composable
fun BackupRestoreScreen(controller: VaultController, preferences: AppPreferences, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backupPw = remember { TextFieldState() }
    val backupConfirm = remember { TextFieldState() }
    val restorePw = remember { TextFieldState() }
    var working by remember { mutableStateOf(false) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var restoreMessage by remember { mutableStateOf<String?>(null) }
    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var summary by remember { mutableStateOf<RestoreCheck.Ready?>(null) }
    var lastBackup by remember { mutableLongStateOf(preferences.lastBackupAt) }

    // Leaving this screen discards any decrypted-but-unconfirmed backup.
    DisposableEffect(Unit) { onDispose { controller.cancelRestore(); restoreBytes?.fill(0) } }

    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        controller.endExpectedBackground()
        if (uri == null) { working = false; exportMessage = "Cancelled."; return@rememberLauncherForActivityResult }
        scope.launch {
            var saved = false
            exportMessage = when (val outcome = controller.createBackup(backupPw.text)) {
                is BackupOutcome.Created -> {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(outcome.bytes) }
                            val readBack = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                            readBack.contentEquals(outcome.bytes)
                        }.getOrDefault(false)
                    } && controller.verifyBackup(outcome.bytes, backupPw.text)
                    if (ok) {
                        saved = true
                        controller.markBackedUp()
                        lastBackup = preferences.lastBackupAt
                        backupPw.clearText(); backupConfirm.clearText()
                        // Say exactly where it went: the picker can open on Drive, Recent, etc., not just Downloads.
                        "Backup saved and checked as \"${displayName(context, uri)}\" in ${locationName(uri)}. " +
                            "Keep the file and its password safe, and separately. When you can, test it by restoring on a spare phone."
                    } else {
                        "Couldn't save or check the backup file. Try another location."
                    }
                }
                BackupOutcome.SameAsMaster -> "Use a different password from your master password."
                is BackupOutcome.Weak -> outcome.reasons.firstOrNull() ?: "Choose a stronger backup password."
                is BackupOutcome.Rejected -> if (outcome.reason == PasswordPolicyException.Reason.TOO_SHORT) "Use at least ${PasswordPolicy.MIN_LENGTH} characters." else "That password is too long."
                BackupOutcome.OutOfMemory -> "Your phone ran short of memory. Close other apps and try again."
            }
            // The picker creates an empty file as soon as you tap Save. If we didn't fill it, remove it so it
            // can't later be mistaken for a backup.
            if (!saved) withContext(Dispatchers.IO) { deleteQuietly(context, uri) }
            working = false
        }
    }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        controller.endExpectedBackground()
        if (uri == null) { restoreMessage = "Cancelled."; return@rememberLauncherForActivityResult }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.use { readCapped(it, VaultBackup.MAX_SIZE + 1) }
                }.getOrNull()
            }
            if (bytes == null || !VaultBackup.looksLikeBackup(bytes)) {
                restoreMessage = "That file isn't a Project Vault backup."
                restoreBytes = null
            } else {
                restoreBytes = bytes
                restoreMessage = "Backup file found. Enter its backup password."
            }
        }
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Backup & restore", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (lastBackup == 0L) "No backup yet." else "Last backup: ${DateFormat.getDateTimeInstance().format(Date(lastBackup * 1000))}",
                style = MaterialTheme.typography.bodyMedium,
            )

            Text("Create an encrypted backup", style = MaterialTheme.typography.titleMedium)
            Text("Choose a backup password that's different from your master password. Without it, the backup can't be opened, by anyone.")
            PasswordField(backupPw, "Backup password", "backup-password")
            PasswordStrengthMeter(backupPw.text)
            PasswordField(backupConfirm, "Type it again", "backup-confirm")
            exportMessage?.let { Text(it, modifier = Modifier.testTag("export-message")) }
            if (working) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(); Text("Encrypting and checking…")
                }
            } else {
                Button(onClick = {
                    exportMessage = when {
                        backupPw.text.toString() != backupConfirm.text.toString() -> "The two passwords don't match."
                        backupPw.text.length < PasswordPolicy.MIN_LENGTH -> "Use at least ${PasswordPolicy.MIN_LENGTH} characters."
                        else -> null
                    }
                    if (exportMessage == null) {
                        working = true
                        controller.expectBackgroundFor()
                        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(Date())
                        createFile.launch("project-vault-backup-$day.pvbak")
                    }
                }, modifier = Modifier.testTag("create-backup")) { Text("Create backup file") }
            }

            HorizontalDivider()
            Text("Restore from a backup", style = MaterialTheme.typography.titleMedium)
            Text("Restoring replaces every account in this vault with the ones in the backup. Your master password and fingerprint setting stay the same.")
            restoreMessage?.let { Text(it, modifier = Modifier.testTag("restore-message")) }
            val s = summary
            when {
                s != null -> {
                    val created = DateFormat.getDateTimeInstance().format(Date(s.createdAtEpochSeconds * 1000))
                    Text("Backup from $created with ${s.names.size} account${if (s.names.size == 1) "" else "s"}:", style = MaterialTheme.typography.titleSmall)
                    s.names.take(50).forEach { Text("• $it") }
                    if (s.names.size > 50) Text("…and ${s.names.size - 50} more")
                    Text(
                        "This will replace your current ${s.currentCount} account${if (s.currentCount == 1) "" else "s"}.",
                        color = MaterialTheme.colorScheme.error,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val ok = controller.confirmRestore()
                                    summary = null; restoreBytes = null
                                    restoreMessage = if (ok) "Restored. Your accounts are back." else "Restore failed. Nothing was changed."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                            modifier = Modifier.testTag("confirm-restore"),
                        ) { Text("Replace my accounts") }
                        OutlinedButton(onClick = { controller.cancelRestore(); summary = null; restoreBytes = null; restoreMessage = "Cancelled. Nothing was changed." }) { Text("Cancel") }
                    }
                }
                restoreBytes != null -> {
                    PasswordField(restorePw, "Backup password", "restore-password")
                    Button(enabled = !working, onClick = {
                        working = true
                        scope.launch {
                            when (val check = controller.checkBackup(restoreBytes!!, restorePw.text)) {
                                is RestoreCheck.Ready -> { summary = check; restoreMessage = null }
                                RestoreCheck.WrongPassword -> restoreMessage = "Incorrect backup password, or the file was changed."
                                RestoreCheck.NotABackup -> restoreMessage = "That file isn't a Project Vault backup."
                                RestoreCheck.Damaged -> restoreMessage = "The backup file is damaged."
                                RestoreCheck.NewerVersion -> restoreMessage = "This backup was made by a newer version of Project Vault. Update the app."
                                RestoreCheck.OutOfMemory -> restoreMessage = "Your phone ran short of memory. Close other apps and try again."
                            }
                            restorePw.clearText()
                            working = false
                        }
                    }, modifier = Modifier.testTag("check-backup")) { Text("Open backup") }
                }
                else -> OutlinedButton(onClick = {
                    controller.expectBackgroundFor()
                    openFile.launch(arrayOf("*/*")) // .pvbak has no registered type, so every file is offered; contents are checked
                }, modifier = Modifier.testTag("choose-backup")) { Text("Choose backup file") }
            }
            TextButton(onClick = onBack) { Text("Back") }
        }
    }
}

/**
 * Reads at most [limit] bytes, so a huge file can't exhaust memory (threat model R20). Works on
 * every supported Android version (InputStream.readNBytes needs Android 13).
 */
private fun readCapped(input: java.io.InputStream, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < limit) {
        val n = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

private fun displayName(context: android.content.Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "the chosen file"

/** Plain-English name of where the picker put the file. */
private fun locationName(uri: Uri): String = when (uri.authority) {
    "com.android.providers.downloads.documents" -> "Downloads on this phone"
    "com.android.externalstorage.documents" -> "this phone's storage"
    "com.google.android.apps.docs.storage" -> "Google Drive"
    "com.android.providers.media.documents" -> "this phone's media storage"
    else -> if (uri.scheme == "file") "this phone's storage" else "the location you chose (${uri.authority})"
}

private fun deleteQuietly(context: android.content.Context, uri: Uri) {
    try {
        android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)
    } catch (_: Exception) {
        // Best effort: some locations don't allow deleting. An empty file is harmless, just untidy.
    }
}
