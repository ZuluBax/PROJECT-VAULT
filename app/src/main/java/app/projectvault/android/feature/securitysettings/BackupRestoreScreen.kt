package app.projectvault.android.feature.securitysettings

import app.projectvault.android.ui.components.announceWhenShown
import app.projectvault.android.ui.components.screenHeading
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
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
 * Spec §7: manual encrypted backups only, no storage permission. The file is always encrypted before it is
 * written. The primary button saves to this phone's local Downloads via MediaStore (reliable and findable,
 * and never leaves the app so the vault can't lock mid-save — see ADR 0014); a secondary button uses the
 * system file picker for any other location (cloud, SD card). The app never auto-uploads anywhere.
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
                        "Backup saved and checked. It's in ${locationName(uri)}, called \"${displayName(context, uri)}\". " +
                            BACKUP_SAFETY_TIP
                    } else {
                        "The backup couldn't be saved or checked. Please try another location."
                    }
                }
                BackupOutcome.SameAsMaster -> "Your backup password must be different from your master password."
                is BackupOutcome.Weak -> outcome.reasons.firstOrNull() ?: "Choose a stronger backup password."
                is BackupOutcome.Rejected -> if (outcome.reason == PasswordPolicyException.Reason.TOO_SHORT) "Use at least ${PasswordPolicy.MIN_LENGTH} characters." else "That password is too long."
                BackupOutcome.OutOfMemory -> "Your phone is low on memory. Close some other apps and try again."
                BackupOutcome.Locked -> "Your vault locked while the file picker was open, so the backup wasn't made. " +
                    "Try again with \"Save backup to this phone\". It's quicker and doesn't leave the app."
                BackupOutcome.Empty -> EMPTY_VAULT_MESSAGE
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
                restoreMessage = "Backup file found. Enter the password for this backup."
            }
        }
    }

    fun backupFileName(): String {
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(Date())
        return "project-vault-backup-$day.pvbak"
    }

    // Returns true when there is something to back up and the two passwords match and are long enough;
    // otherwise sets the message and returns false. Runs before the file picker, so an empty vault never opens it.
    fun backupPasswordsOk(): Boolean {
        exportMessage = when {
            controller.accounts.value.isEmpty() -> EMPTY_VAULT_MESSAGE
            backupPw.text.toString() != backupConfirm.text.toString() -> "The two passwords don't match."
            backupPw.text.length < PasswordPolicy.MIN_LENGTH -> "Use at least ${PasswordPolicy.MIN_LENGTH} characters."
            else -> null
        }
        return exportMessage == null
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Backup & restore", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            Text(
                if (lastBackup == 0L) "No backup yet." else "Last backup: ${DateFormat.getDateTimeInstance().format(Date(lastBackup * 1000))}",
                style = MaterialTheme.typography.bodyMedium,
            )

            Text("Create an encrypted backup", style = MaterialTheme.typography.titleMedium)
            Text("Choose a backup password that's different from your master password. Without it, nobody can open the backup, not even you.")
            PasswordField(backupPw, "Backup password", "backup-password")
            PasswordStrengthMeter(backupPw.text)
            PasswordField(backupConfirm, "Confirm password", "backup-confirm")
            exportMessage?.let { Text(it, modifier = Modifier.testTag("export-message").announceWhenShown()) }
            if (working) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(); Text("Encrypting and checking your backup…")
                }
            } else {
                // Primary path: save straight into this phone's Downloads with no file picker. This never
                // leaves the app, so the vault can't lock mid-save, and the file always lands somewhere every
                // file manager can see it.
                Button(onClick = {
                    if (backupPasswordsOk()) {
                        working = true
                        scope.launch {
                            try {
                                exportMessage = saveBackupToDownloads(context, controller, backupFileName(), backupPw.text) {
                                    lastBackup = preferences.lastBackupAt
                                    backupPw.clearText(); backupConfirm.clearText()
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e // the screen is gone; don't break structured cancellation
                            } catch (e: Exception) {
                                // Must never end silently (the original ColorOS bug): always say something.
                                exportMessage = "The backup couldn't be saved. Please try \"Choose where to save…\" below."
                            } finally {
                                working = false
                            }
                        }
                    }
                }, modifier = Modifier.testTag("create-backup")) { Text("Save backup to this phone") }
                // Secondary path: let the user pick any location via the system picker.
                TextButton(onClick = {
                    if (backupPasswordsOk()) {
                        working = true
                        controller.expectBackgroundFor()
                        createFile.launch(backupFileName())
                    }
                }, modifier = Modifier.testTag("create-backup-elsewhere")) { Text("Choose where to save…") }
                // The picker opens on phone storage; Drive and SD cards only show up in its side menu.
                Text(
                    "Opens your phone's file picker. To save to Google Drive or an SD card, tap the menu (☰) " +
                        "in the picker and choose it there. Drive only shows up if its app is installed.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            HorizontalDivider()
            Text("Restore from a backup", style = MaterialTheme.typography.titleMedium)
            Text("Restoring replaces every account in this vault with the ones in the backup. Your master password and fingerprint setting stay the same.")
            restoreMessage?.let { Text(it, modifier = Modifier.testTag("restore-message").announceWhenShown()) }
            val s = summary
            when {
                s != null -> {
                    val created = DateFormat.getDateTimeInstance().format(Date(s.createdAtEpochSeconds * 1000))
                    Text("Backup from $created, containing ${s.names.size} account${if (s.names.size == 1) "" else "s"}:", style = MaterialTheme.typography.titleSmall)
                    s.names.take(50).forEach { Text("• $it") }
                    if (s.names.size > 50) Text("…and ${s.names.size - 50} more")
                    // Only warn when something would actually be overwritten (an empty vault loses nothing).
                    val replacing = s.currentCount > 0
                    if (replacing) {
                        Text(
                            "This will replace your current ${s.currentCount} account${if (s.currentCount == 1) "" else "s"}.",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val ok = controller.confirmRestore()
                                    summary = null; restoreBytes = null
                                    restoreMessage = if (ok) "Restore complete. Your accounts are back." else "Restore failed. Nothing was changed."
                                }
                            },
                            colors = if (replacing) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier.testTag("confirm-restore"),
                        ) { Text(if (replacing) "Replace my accounts" else "Restore accounts") }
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
                                RestoreCheck.WrongPassword -> restoreMessage = "The backup password is incorrect, or the file has been changed."
                                RestoreCheck.NotABackup -> restoreMessage = "That file isn't a Project Vault backup."
                                RestoreCheck.Damaged -> restoreMessage = "This backup file is damaged and can't be opened."
                                RestoreCheck.NewerVersion -> restoreMessage = "This backup was made by a newer version of Project Vault. Please update the app to restore it."
                                RestoreCheck.OutOfMemory -> restoreMessage = "Your phone is low on memory. Close some other apps and try again."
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
    else -> if (uri.scheme == "file") "this phone's storage" else "the location you chose"
}

private fun deleteQuietly(context: android.content.Context, uri: Uri) {
    try {
        android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)
    } catch (_: Exception) {
        // Best effort: some locations don't allow deleting. An empty file is harmless, just untidy.
    }
}

/**
 * Encrypts the vault and writes it straight into the public Downloads folder via MediaStore. No storage
 * permission is needed on Android 10+ (our minimum), and crucially this does not open the system file
 * picker, so the app never goes to the background and the vault can't lock part-way through (the bug that
 * made backups silently fail on some ColorOS phones). Returns the message to show the user.
 */
private suspend fun saveBackupToDownloads(
    context: Context,
    controller: VaultController,
    fileName: String,
    password: CharSequence,
    onSaved: () -> Unit,
): String = when (val outcome = controller.createBackup(password)) {
    is BackupOutcome.Created -> {
        val uri = withContext(Dispatchers.IO) { writeToDownloads(context, fileName, outcome.bytes) }
        if (uri != null && controller.verifyBackup(outcome.bytes, password)) {
            controller.markBackedUp()
            onSaved()
            "Backup saved and checked. It's in your Download folder, called \"${displayName(context, uri)}\". " +
                "To find it, open your Files app. " + BACKUP_SAFETY_TIP
        } else {
            "The backup couldn't be saved to this phone. Please try \"Choose where to save…\" below."
        }
    }
    BackupOutcome.SameAsMaster -> "Your backup password must be different from your master password."
    is BackupOutcome.Weak -> outcome.reasons.firstOrNull() ?: "Choose a stronger backup password."
    is BackupOutcome.Rejected ->
        if (outcome.reason == PasswordPolicyException.Reason.TOO_SHORT) "Use at least ${PasswordPolicy.MIN_LENGTH} characters."
        else "That password is too long."
    BackupOutcome.OutOfMemory -> "Your phone is low on memory. Close some other apps and try again."
    BackupOutcome.Locked -> "Your vault locked before the backup was made. Unlock the app and try again. It only takes a moment."
    BackupOutcome.Empty -> EMPTY_VAULT_MESSAGE
}

private const val BACKUP_SAFETY_TIP =
    "Keep the file and its password safe, and store them in different places. " +
        "When you can, test the backup by restoring it on a spare phone."
private const val EMPTY_VAULT_MESSAGE = "There's nothing to back up yet. Add an account first."

/**
 * Writes [bytes] to a new file in Downloads, then reads it back and checks it matches. Returns the file's
 * Uri on success (so the caller can show its real name), or null if anything went wrong. A half-written
 * file is removed so it can't be mistaken for a good backup.
 */
private fun writeToDownloads(context: Context, fileName: String, bytes: ByteArray): Uri? {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.Downloads.IS_PENDING, 1) // hidden from other apps until we finish writing
    }
    var uri: Uri? = null
    return try {
        uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
        val readBack = resolver.openInputStream(uri)!!.use { it.readBytes() }
        if (!readBack.contentEquals(bytes)) {
            runCatching { resolver.delete(uri!!, null, null) }
            return null
        }
        values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        uri
    } catch (_: Exception) {
        uri?.let { runCatching { resolver.delete(it, null, null) } }
        null
    }
}
