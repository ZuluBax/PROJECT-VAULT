package app.projectvault.android.data

import android.content.Context

/** Auto-lock choices from spec §2.3. */
enum class LockTimeout(val seconds: Int, val label: String) {
    IMMEDIATE(0, "Immediately"),
    SECONDS_30(30, "After 30 seconds"),
    MINUTE_1(60, "After 1 minute"),
    MINUTES_5(300, "After 5 minutes"),
}

/**
 * Non-secret settings only (never secrets: spec §4). Stored in app-private SharedPreferences, which
 * the backup rules exclude like everything else.
 */
class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var lockTimeout: LockTimeout
        get() = LockTimeout.entries.firstOrNull { it.name == prefs.getString(KEY_LOCK_TIMEOUT, null) } ?: LockTimeout.IMMEDIATE
        set(value) { prefs.edit().putString(KEY_LOCK_TIMEOUT, value.name).apply() }

    /** commit() (not apply()): a failed attempt is on disk before the result is shown, so killing the app can't undo it. */
    val throttleStore = object : UnlockThrottle.Store {
        override var failures: Int
            get() = prefs.getInt(KEY_FAILURES, 0)
            set(value) { prefs.edit().putInt(KEY_FAILURES, value).commit() }
        override var lastFailureAtMillis: Long
            get() = prefs.getLong(KEY_LAST_FAILURE, 0)
            set(value) { prefs.edit().putLong(KEY_LAST_FAILURE, value).commit() }
    }

    companion object {
        const val FILE_NAME = "project_vault_settings"
        private const val KEY_LOCK_TIMEOUT = "lock_timeout"
        private const val KEY_FAILURES = "unlock_failures"
        private const val KEY_LAST_FAILURE = "unlock_last_failure"
    }
}
