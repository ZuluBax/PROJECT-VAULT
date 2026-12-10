package app.projectvault.android

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.projectvault.android.data.ThemeMode
import app.projectvault.android.ui.ProjectVaultApp
import app.projectvault.android.ui.theme.ProjectVaultTheme

/**
 * The app's only activity. Every screen is a Compose destination inside it, so the screenshot
 * protection below covers the whole app (threat model R8). A FragmentActivity because the system
 * biometric prompt (androidx.biometric) needs one.
 */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // FLAG_SECURE must be set before any content is drawn: it blocks screenshots, screen
        // recording, casting and the recent-apps preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        super.onCreate(savedInstanceState)
        // Threat model R23: ignore taps while another app draws over this window (tapjacking), so
        // an invisible overlay can't trick the user into revealing, copying or deleting.
        window.decorView.filterTouchesWhenObscured = true
        enableEdgeToEdge()
        val container = (application as ProjectVaultApplication).container
        setContent {
            val mode by container.preferences.themeMode.collectAsStateWithLifecycle()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            ProjectVaultTheme(darkTheme = dark) {
                ProjectVaultApp(container)
            }
        }
    }
}
