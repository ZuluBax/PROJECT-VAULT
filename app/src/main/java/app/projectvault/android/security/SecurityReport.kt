package app.projectvault.android.security

import app.projectvault.android.data.LockTimeout
import app.projectvault.android.keystore.BiometricKeys
import app.projectvault.android.keystore.IntegrityVerdict
import app.projectvault.android.vault.KdfSummary

/** One line of the security report. Every value is checked when the report opens, not hard-coded. */
data class ReportItem(val title: String, val level: Level, val detail: String) {
    enum class Level { GOOD, ADVICE, WARNING }
}

/**
 * Pure judgements, kept separate from Android so each can be tested directly, including the "bad" cases
 * that can't happen on a correctly built app (e.g. the INTERNET permission appearing).
 */
object SecurityReport {
    fun integrity(verdict: IntegrityVerdict?): ReportItem = when (verdict) {
        null -> ReportItem("Phone security check", ReportItem.Level.ADVICE, "Checking…")
        is IntegrityVerdict.Trusted -> ReportItem(
            "Phone security check", ReportItem.Level.GOOD,
            (if (verdict.selfSignedSystem) "Passed. This phone runs a custom system with a locked bootloader"
            else "Passed. This phone runs official, verified software with a locked bootloader") +
                ", confirmed by its security chip.",
        )
        is IntegrityVerdict.Untrusted -> ReportItem(
            "Phone security check", ReportItem.Level.WARNING,
            "This phone failed the security check (${verdict.reason.name.lowercase().replace('_', ' ')}). Project Vault won't open on it.",
        )
    }

    fun internet(requestedPermissions: Collection<String>): ReportItem =
        if ("android.permission.INTERNET" in requestedPermissions) {
            ReportItem("No internet access", ReportItem.Level.WARNING, "This copy of the app can access the internet, so it isn't a genuine Project Vault build. Uninstall it and install the official version.")
        } else {
            ReportItem("No internet access", ReportItem.Level.GOOD, "The app has no permission to use the internet, so it can't send your data anywhere. (Checked just now with Android.)")
        }

    fun androidBackup(allowBackupFlag: Boolean): ReportItem =
        if (allowBackupFlag) ReportItem("Excluded from Android cloud backup", ReportItem.Level.WARNING, "Android is allowed to copy this app's data to the cloud, so this isn't a genuine Project Vault build.")
        else ReportItem("Excluded from Android cloud backup", ReportItem.Level.GOOD, "Android never copies the vault to Google's cloud backup or to a new phone. Only your own encrypted backups leave the phone.")

    fun screenshots(flagSecure: Boolean): ReportItem =
        if (flagSecure) ReportItem("Screenshot protection", ReportItem.Level.GOOD, "Screenshots, screen recordings and the recent-apps preview show a blank screen.")
        else ReportItem("Screenshot protection", ReportItem.Level.WARNING, "Screenshot protection is off, so your codes could appear in screenshots.")

    fun vault(kdf: KdfSummary?): ReportItem = when {
        kdf == null -> ReportItem("Vault encryption", ReportItem.Level.ADVICE, "Unlock to check.")
        kdf.meetsCurrentDefault -> ReportItem("Vault encryption", ReportItem.Level.GOOD, "AES-256-GCM. Your master password is protected by Argon2id (${kdf.memoryMiB} MiB, ${kdf.passes} passes).")
        else -> ReportItem("Vault encryption", ReportItem.Level.ADVICE, "AES-256-GCM, but your password protection uses older settings (Argon2id ${kdf.memoryMiB} MiB, ${kdf.passes} passes). Change your master password to upgrade it.")
    }

    fun biometric(enabled: Boolean, key: BiometricKeys.KeyDescription?): ReportItem = when {
        !enabled -> ReportItem("Fingerprint or face unlock", ReportItem.Level.GOOD, "Off. Only your master password opens the vault.")
        key == null -> ReportItem("Fingerprint or face unlock", ReportItem.Level.ADVICE, "On. Project Vault couldn't check where the unlock key is stored.")
        key.strongBox == true -> ReportItem("Fingerprint or face unlock", ReportItem.Level.GOOD, "On. The unlock key is kept in your phone's dedicated security chip and only works with your fingerprint or face.")
        key.inSecureHardware -> ReportItem("Fingerprint or face unlock", ReportItem.Level.GOOD, "On. The unlock key is kept in your phone's secure hardware and only works with your fingerprint or face.")
        else -> ReportItem("Fingerprint or face unlock", ReportItem.Level.ADVICE, "On, but this phone keeps the key in software only. It's safer to turn this off and use only your password.")
    }

    /** [vaultChangedAt] and [lastBackupAt] are epoch seconds; 0 = never. */
    fun backup(accountCount: Int, lastBackupAt: Long, vaultChangedAt: Long, now: Long): ReportItem = when {
        accountCount == 0 -> ReportItem("Backup", ReportItem.Level.ADVICE, "No accounts yet. Make a backup once you've added some.")
        lastBackupAt == 0L -> ReportItem("Backup", ReportItem.Level.WARNING, "No backup yet. If this phone is lost, broken or blocked, you'll lose your accounts. Make one in Backup & restore.")
        vaultChangedAt > lastBackupAt -> ReportItem("Backup", ReportItem.Level.ADVICE, "Your accounts have changed since your last backup (${daysAgo(lastBackupAt, now)}). Make a new backup.")
        else -> ReportItem("Backup", ReportItem.Level.GOOD, "Your last backup (${daysAgo(lastBackupAt, now)}) includes all your accounts.")
    }

    fun autoLock(timeout: LockTimeout): ReportItem =
        if (timeout == LockTimeout.IMMEDIATE) ReportItem("Auto-lock", ReportItem.Level.GOOD, "Locks as soon as you leave the app.")
        else ReportItem("Auto-lock", ReportItem.Level.ADVICE, "Locks ${timeout.label.removePrefix("After ")} after you leave the app. \"Immediately\" is safest.")

    private fun daysAgo(then: Long, now: Long): String {
        val days = ((now - then).coerceAtLeast(0) / 86_400)
        return when (days) { 0L -> "today"; 1L -> "yesterday"; else -> "$days days ago" }
    }
}
