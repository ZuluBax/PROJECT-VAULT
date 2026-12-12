package app.projectvault.android.feature.importing

import app.projectvault.android.ui.components.announceWhenShown
import app.projectvault.android.ui.components.screenHeading
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import app.projectvault.android.data.VaultController
import app.projectvault.android.feature.qrscanner.CameraScanner
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.ui.components.PasswordField
import app.projectvault.android.vault.importing.ImportFailure
import app.projectvault.android.vault.importing.ImportResult
import app.projectvault.android.vault.importing.Importer
import app.projectvault.android.vault.importing.SkippedEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Mode { CHOOSE, GOOGLE_SCAN, FILE_PASSWORD, PREVIEW, DONE }

/** What's about to be imported. Held in memory only (never saved state); wiped when the screen closes. */
private class Plan(val source: String, val toAdd: List<ProvisioningData>, val duplicates: List<ProvisioningData>, val skipped: List<SkippedEntry>, val fileUri: Uri?)

/**
 * Bring accounts in from Google Authenticator (export QR codes), Aegis or 2FAS (export files).
 * Read on this phone only; nothing is uploaded. Every account is validated like a scanned QR code.
 */
@Composable
fun ImportScreen(controller: VaultController, onBackup: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(Mode.CHOOSE) }
    var message by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<Plan?>(null) }
    var fileBytes by remember { mutableStateOf<ByteArray?>(null) }
    var fileUri by remember { mutableStateOf<Uri?>(null) }
    var imported by remember { mutableIntStateOf(0) }
    val filePassword = remember { TextFieldState() }
    val googleBatches = remember { mutableStateMapOf<Int, ImportResult>() }
    var googleBatchSize by remember { mutableIntStateOf(0) }
    var googleBatchId by remember { mutableStateOf<Int?>(null) }

    fun wipeAll() {
        googleBatches.values.forEach { it.wipe() }
        plan?.let { p -> (p.toAdd + p.duplicates).forEach { it.parameters.wipe() } }
        fileBytes?.fill(0)
    }
    DisposableEffect(Unit) { onDispose { wipeAll() } }

    fun showPlan(source: String, results: List<ImportResult>, uri: Uri?) {
        val all = results.flatMap { it.accounts }
        val (fresh, dupes) = controller.splitDuplicates(all)
        plan = Plan(source, fresh, dupes, results.flatMap { it.skipped }, uri)
        message = null
        mode = Mode.PREVIEW
    }

    fun failureText(kind: ImportFailure.Kind) = when (kind) {
        ImportFailure.Kind.NOT_RECOGNISED -> "This isn't an Aegis or 2FAS export file, or a Google Authenticator export code."
        ImportFailure.Kind.NEEDS_PASSWORD -> "This export is password-protected. Enter the password you set in the other app."
        ImportFailure.Kind.WRONG_PASSWORD -> "Incorrect password for this export, or the file was changed."
        ImportFailure.Kind.DAMAGED -> "This export is damaged or incomplete."
        ImportFailure.Kind.TOO_LARGE -> "This export is too large to import (more than ${Importer.MAX_ENTRIES} accounts or ${Importer.MAX_FILE_SIZE / (1024 * 1024)} MB)."
        ImportFailure.Kind.UNSUPPORTED_VERSION -> "This export was made by a version of that app that Project Vault doesn't support yet."
        ImportFailure.Kind.NOT_ENOUGH_MEMORY -> "Your phone is low on memory. Close some other apps and try again."
    }

    fun readFile(password: CharSequence?) {
        val bytes = fileBytes ?: return
        working = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default) { Importer.readFile(bytes, password) }
                showPlan(result.format.label, listOf(result), fileUri)
            } catch (e: ImportFailure) {
                message = failureText(e.kind)
                if (e.kind == ImportFailure.Kind.NEEDS_PASSWORD || e.kind == ImportFailure.Kind.WRONG_PASSWORD) mode = Mode.FILE_PASSWORD
            } finally {
                filePassword.clearText()
                working = false
            }
        }
    }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        controller.endExpectedBackground()
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { readCapped(it, Importer.MAX_FILE_SIZE + 1) } }.getOrNull()
            }
            if (bytes == null) { message = "That file couldn't be read. Please try again."; return@launch }
            fileBytes = bytes
            fileUri = uri
            if (Importer.isEncryptedFile(bytes)) { mode = Mode.FILE_PASSWORD; message = null } else readFile(null)
        }
    }

    var hasCamera by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> hasCamera = granted }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Import from another app", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("import-message").announceWhenShown()) }
            when (mode) {
                Mode.CHOOSE -> {
                    Text("Your accounts are read on this phone only. Nothing is uploaded.")
                    Text("Google Authenticator", style = MaterialTheme.typography.titleMedium)
                    Text("In Google Authenticator, open the menu → Transfer accounts → Export accounts. It shows one or more QR codes: scan each one here.")
                    Button(onClick = { mode = Mode.GOOGLE_SCAN; message = null }) { Text("Scan Google export codes") }
                    HorizontalDivider()
                    Text("Aegis or 2FAS", style = MaterialTheme.typography.titleMedium)
                    Text("Export (or back up) your accounts in that app, then choose the file here. Password-protected exports are supported.")
                    OutlinedButton(onClick = {
                        controller.expectBackgroundFor()
                        openFile.launch(arrayOf("*/*"))
                    }, modifier = Modifier.testTag("choose-import-file")) { Text("Choose export file") }
                    TextButton(onClick = onDone) { Text("Cancel") }
                }
                Mode.GOOGLE_SCAN -> {
                    if (googleBatchSize > 1) Text("Scanned ${googleBatches.size} of $googleBatchSize export codes.", style = MaterialTheme.typography.titleMedium)
                    if (!hasCamera) {
                        Text("Project Vault needs the camera to read the export codes. Images stay on this phone.")
                        Button(onClick = { askCamera.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                    } else {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                            CameraScanner { text ->
                                try {
                                    val r = Importer.readGoogleMigration(text)
                                    val batch = r.batch!!
                                    if (googleBatchId != null && googleBatchId != batch.id) { message = "That code belongs to a different export. Scan only the codes from one export."; r.wipe(); return@CameraScanner }
                                    googleBatchId = batch.id
                                    googleBatchSize = batch.size
                                    googleBatches.put(batch.index, r)?.wipe()
                                    message = null
                                    if (googleBatches.size == batch.size) showPlan("Google Authenticator", googleBatches.toSortedMap().values.toList(), null)
                                } catch (e: ImportFailure) {
                                    message = if (e.kind == ImportFailure.Kind.NOT_RECOGNISED) "That isn't a Google Authenticator export code." else failureText(e.kind)
                                }
                            }
                        }
                    }
                    if (googleBatches.isNotEmpty() && googleBatches.size < googleBatchSize) {
                        OutlinedButton(onClick = { showPlan("Google Authenticator", googleBatches.toSortedMap().values.toList(), null) }) { Text("Continue with the codes scanned so far") }
                    }
                    TextButton(onClick = { mode = Mode.CHOOSE }) { Text("Back") }
                }
                Mode.FILE_PASSWORD -> {
                    Text("Enter the password you set when exporting from the other app.")
                    PasswordField(filePassword, "Export password", "import-password")
                    if (working) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { CircularProgressIndicator(); Text("Decrypting…") }
                    else Button(onClick = { readFile(filePassword.text) }, modifier = Modifier.testTag("import-unlock")) { Text("Open export") }
                    TextButton(onClick = { mode = Mode.CHOOSE; message = null }) { Text("Back") }
                }
                Mode.PREVIEW -> {
                    val p = plan!!
                    Text("Importing from ${p.source}", style = MaterialTheme.typography.titleMedium)
                    if (p.toAdd.isEmpty()) Text("Nothing new to import.") else {
                        Text("Ready to import ${p.toAdd.size} account${if (p.toAdd.size == 1) "" else "s"}:")
                        p.toAdd.take(100).forEach { Text("• ${it.issuer.ifEmpty { it.accountName }}${if (it.issuer.isNotEmpty() && it.accountName.isNotEmpty()) " – ${it.accountName}" else ""}") }
                    }
                    if (p.duplicates.isNotEmpty()) Text("Skipped because they're already in Project Vault: ${p.duplicates.size}")
                    if (p.skipped.isNotEmpty()) {
                        Text("These can't be imported (${p.skipped.size}):", style = MaterialTheme.typography.titleSmall)
                        p.skipped.take(50).forEach { Text("• ${it.label}: ${it.reason.userMessage}", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (p.toAdd.isNotEmpty()) {
                        if (working) CircularProgressIndicator() else Button(onClick = {
                            working = true
                            scope.launch {
                                imported = controller.importAccounts(p.toAdd)
                                working = false
                                mode = Mode.DONE
                            }
                        }, modifier = Modifier.testTag("confirm-import")) { Text("Import ${p.toAdd.size} account${if (p.toAdd.size == 1) "" else "s"}") }
                    }
                    TextButton(onClick = { wipeAll(); plan = null; googleBatches.clear(); googleBatchId = null; googleBatchSize = 0; mode = Mode.CHOOSE }) { Text("Cancel") }
                }
                Mode.DONE -> {
                    Text("Imported $imported account${if (imported == 1) "" else "s"}.", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("import-done"))
                    Text("Before you remove anything from the other app, open a few accounts here and check that the codes match.")
                    val uri = plan?.fileUri
                    if (uri != null) {
                        Text("The export file may contain your secrets without encryption. Delete it once you've checked everything works.")
                        OutlinedButton(onClick = {
                            scope.launch {
                                val deleted = withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false) }
                                message = if (deleted) "Export file deleted." else "The file couldn't be deleted from here. Please delete it using your Files app."
                            }
                        }) { Text("Delete the export file") }
                    }
                    Button(onClick = onBackup) { Text("Make a fresh backup") }
                    TextButton(onClick = onDone) { Text("Done") }
                }
            }
        }
    }
}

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
