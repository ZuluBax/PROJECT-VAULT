package app.projectvault.android.data

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Auto-lock choices from spec §2.3. */
enum class LockTimeout(val seconds: Int, val label: String) {
    IMMEDIATE(0, "Immediately"),
    SECONDS_30(30, "After 30 seconds"),
    MINUTE_1(60, "After 1 minute"),
    MINUTES_5(300, "After 5 minutes"),
}

enum class ThemeMode(val label: String) { SYSTEM("Follow system"), LIGHT("Light"), DARK("Dark") }

/** Password-stretching strength (Feature 4). MAXIMUM is slower to unlock but harder to brute-force. */
enum class KdfProfile(val label: String) {
    STANDARD("Standard (faster unlock)"),
    MAXIMUM("Maximum (slower unlock, stronger)"),
}

/** How many wrong master passwords before the vault is erased (Feature 3). 0 = never (default). */
val WIPE_OPTIONS = listOf(0, 10, 20, 30)

/** How long a revealed code stays visible (spec §2.1, default 30 s). */
val REVEAL_SECONDS_OPTIONS = listOf(10, 30, 60)
/** How long a copied code stays on the clipboard (spec §2.1: short and configurable). */
val CLIPBOARD_SECONDS_OPTIONS = listOf(15, 30, 60)

/**
 * Non-secret settings only (never secrets: spec §4). Stored in app-private SharedPreferences, which
 * the backup rules exclude like everything else.
 */
class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var lockTimeout: LockTimeout
        get() = LockTimeout.entries.firstOrNull { it.name == prefs.getString(KEY_LOCK_TIMEOUT, null) } ?: LockTimeout.IMMEDIATE
        set(value) { prefs.edit { putString(KEY_LOCK_TIMEOUT, value.name) } }

    private val _themeMode = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeMode.SYSTEM,
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()
    fun setThemeMode(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME, mode.name) }
        _themeMode.value = mode
    }

    var revealSeconds: Int
        get() = prefs.getInt(KEY_REVEAL, 30).takeIf { it in REVEAL_SECONDS_OPTIONS } ?: 30
        set(value) { require(value in REVEAL_SECONDS_OPTIONS); prefs.edit { putInt(KEY_REVEAL, value) } }

    var clipboardClearSeconds: Int
        get() = prefs.getInt(KEY_CLIPBOARD, 30).takeIf { it in CLIPBOARD_SECONDS_OPTIONS } ?: 30
        set(value) { require(value in CLIPBOARD_SECONDS_OPTIONS); prefs.edit { putInt(KEY_CLIPBOARD, value) } }

    /** When the last backup was saved and checked (epoch seconds; 0 = never). Used for the reminder. */
    var lastBackupAt: Long
        get() = prefs.getLong(KEY_LAST_BACKUP, 0)
        set(value) { prefs.edit { putLong(KEY_LAST_BACKUP, value) } }

    var kdfProfile: KdfProfile
        get() = KdfProfile.entries.firstOrNull { it.name == prefs.getString(KEY_KDF, null) } ?: KdfProfile.STANDARD
        set(value) { prefs.edit { putString(KEY_KDF, value.name) } }

    /** 0 = disabled. When > 0, the vault is erased after this many consecutive wrong master passwords. */
    var wipeAfterFailures: Int
        get() = prefs.getInt(KEY_WIPE, 0).takeIf { it in WIPE_OPTIONS } ?: 0
        set(value) { require(value in WIPE_OPTIONS); prefs.edit { putInt(KEY_WIPE, value) } }

    /** commit (not apply): a failed attempt is on disk before the result is shown, so killing the app can't undo it. */
    @SuppressLint("ApplySharedPref") // deliberate, see above
    val throttleStore = object : UnlockThrottle.Store {
        override var failures: Int
            get() = prefs.getInt(KEY_FAILURES, 0)
            set(value) { prefs.edit(commit = true) { putInt(KEY_FAILURES, value) } }
        override var lastFailureAtMillis: Long
            get() = prefs.getLong(KEY_LAST_FAILURE, 0)
            set(value) { prefs.edit(commit = true) { putLong(KEY_LAST_FAILURE, value) } }
    }

    companion object {
        const val FILE_NAME = "project_vault_settings"
        private const val KEY_LOCK_TIMEOUT = "lock_timeout"
        private const val KEY_THEME = "theme"
        private const val KEY_LAST_BACKUP = "last_backup_at"
        private const val KEY_KDF = "kdf_profile"
        private const val KEY_WIPE = "wipe_after_failures"
        private const val KEY_REVEAL = "reveal_seconds"
        private const val KEY_CLIPBOARD = "clipboard_seconds"
        private const val KEY_FAILURES = "unlock_failures"
        private const val KEY_LAST_FAILURE = "unlock_last_failure"
    }
}
