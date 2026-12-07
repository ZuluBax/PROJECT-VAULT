package io.github.zulubax.projectvault

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.zulubax.projectvault.ui.ProjectVaultNavHost
import io.github.zulubax.projectvault.ui.theme.ProjectVaultTheme

/**
 * The app's only activity. Every screen is a Compose destination inside it, so the screenshot
 * protection below covers the whole app (threat model R8).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // FLAG_SECURE must be set before any content is drawn: it blocks screenshots, screen
        // recording, casting and the recent-apps preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ProjectVaultTheme {
                ProjectVaultNavHost()
            }
        }
    }
}
