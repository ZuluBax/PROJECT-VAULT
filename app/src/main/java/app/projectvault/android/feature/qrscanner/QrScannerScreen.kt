package app.projectvault.android.feature.qrscanner

import app.projectvault.android.ui.components.announceWhenShown
import app.projectvault.android.ui.components.screenHeading
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.projectvault.android.data.AccountRepository
import app.projectvault.android.feature.accounts.AccountPreviewCard
import app.projectvault.android.totp.OtpAuthUriParser
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.ProvisioningResult
import java.util.concurrent.Executors

/**
 * Scan an otpauth:// QR code (spec §6). Camera permission is asked for here, only after the user
 * chose to scan. The scanned account is shown for confirmation and is never saved automatically.
 * The scanned data is held in plain `remember` state (never saved state), so it can't reach disk.
 */
@Composable
fun QrScannerScreen(repository: AccountRepository, onSaved: () -> Unit, onManualEntry: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var permissionDenied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        permissionDenied = !granted
    }
    var found by remember { mutableStateOf<ProvisioningData?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Scan QR code", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading())
            val data = found
            when {
                data != null -> AccountPreviewCard(
                    data,
                    onSave = { scope.launch { repository.add(data); found = null; onSaved() } },
                    onCancel = { found = null; problem = null },
                )
                !hasPermission -> {
                    Text("Project Vault needs the camera to read the QR code. Images are processed on your phone and never saved or sent anywhere.")
                    if (permissionDenied) {
                        Text(
                            "Camera access is turned off. You can allow it in your phone's Settings, or enter the setup key manually.",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
                    OutlinedButton(onClick = onManualEntry) { Text("Enter setup key manually") }
                }
                else -> {
                    Text("Point the camera at the QR code on the website.")
                    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                        CameraScanner { text ->
                            when (val result = OtpAuthUriParser.parse(text)) {
                                is ProvisioningResult.Valid -> { found = result.data; problem = null }
                                is ProvisioningResult.Invalid -> problem = result.errors.first().userMessage
                            }
                        }
                    }
                    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.announceWhenShown()) }
                    OutlinedButton(onClick = onManualEntry) { Text("Enter setup key manually") }
                }
            }
            TextButton(onClick = onBack) { Text("Cancel") }
        }
    }
}

/**
 * Live camera preview plus frame analysis. The camera runs only while this composable is on
 * screen: leaving it (e.g. once a valid code is found) unbinds the camera and stops the worker thread.
 */
@Composable
internal fun CameraScanner(onText: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }

    DisposableEffect(lifecycleOwner) {
        val executor = Executors.newSingleThreadExecutor()
        val decoder = QrCodeDecoder()
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var lastText: String? = null
        val preview = Preview.Builder().build().apply { setSurfaceProvider { surfaceRequest = it } }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysis.setAnalyzer(executor) { image ->
            try {
                val text = decoder.decode(image)
                // Report each distinct QR once, not 30 times a second.
                if (text != null && text != lastText) {
                    lastText = text
                    mainExecutor.execute { onText(text) }
                }
            } finally {
                image.close()
            }
        }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        providerFuture.addListener({
            provider = providerFuture.get().also {
                it.unbindAll()
                it.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }
        }, mainExecutor)
        onDispose {
            provider?.unbind(preview, analysis)
            analysis.clearAnalyzer()
            executor.shutdown()
        }
    }

    surfaceRequest?.let { CameraXViewfinder(surfaceRequest = it, modifier = Modifier.fillMaxSize()) }
}
