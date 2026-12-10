package app.projectvault.android

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.projectvault.android.data.AppPreferences
import app.projectvault.android.data.UnlockThrottle
import app.projectvault.android.data.VaultController
import app.projectvault.android.keystore.BiometricKeys
import app.projectvault.android.vault.VaultManager
import app.projectvault.android.vault.VaultStore
import java.io.File
import app.projectvault.android.security.IntegrityGate
import app.projectvault.android.security.SensitiveClipboard
import kotlinx.coroutines.MainScope

/** Manual dependency injection (ADR 0003): every shared object is created here, once. */
class AppContainer(context: Context) {
    private val appScope = MainScope()
    val preferences = AppPreferences(context)
    val clipboard = SensitiveClipboard(context, appScope)
    /** Release: block on untrusted phones. Debug: warn only (ADR 0011). */
    val integrity = IntegrityGate.forDevice(enforce = !BuildConfig.DEBUG, scope = appScope)
    /** noBackupFilesDir: Android never includes it in cloud backup or device transfer (threat model R13). */
    val vaultDirectory = File(context.noBackupFilesDir, "vault")
    val vault = VaultController(
        manager = VaultManager.forApp(VaultStore(vaultDirectory)) { preferences.kdfProfile == app.projectvault.android.data.KdfProfile.MAXIMUM },
        keys = BiometricKeys(),
        throttle = UnlockThrottle(preferences.throttleStore) { System.currentTimeMillis() },
        prefs = preferences,
        appScope = appScope,
    )
    /** The device clock (spec §5: no network time). A function so tests can supply a fixed time. */
    val clock: () -> Long = { System.currentTimeMillis() / 1000 }
}

class ProjectVaultApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.integrity.check() // every app start, before anything can be unlocked
        // Whole-app foreground/background, not per screen: rotating the phone or opening the
        // camera-permission dialog must not lock the vault.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = container.vault.onAppForeground()
            override fun onStop(owner: LifecycleOwner) = container.vault.onAppBackground()
        })
        // Lock immediately when the screen turns off: a strong "the user walked away" signal, stronger than
        // the auto-lock timeout. A runtime receiver (not in the manifest), so nothing is exported.
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_SCREEN_OFF) container.vault.onScreenOff()
                }
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
        )
    }
}
