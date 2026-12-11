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
        null -> ReportItem("Phone security check", ReportItem.Level.ADVICE, "Still checking.")
        is IntegrityVerdict.Trusted -> ReportItem(
            "Phone security check", ReportItem.Level.GOOD,
            (if (verdict.selfSignedSystem) "Custom system with a locked bootloader" else "Locked bootloader and official, verified system") +
                ", confirmed by the phone's security chip" + (if (verdict.strongBox) " (StrongBox)." else "."),
        )
        is IntegrityVerdict.Untrusted -> ReportItem(
            "Phone security check", ReportItem.Level.WARNING,
            "This phone failed the check (${verdict.reason.name.lowercase().replace('_', ' ')}). Release builds refuse to open here.",
        )
    }

    fun internet(requestedPermissions: Collection<String>): ReportItem =
        if ("android.permission.INTERNET" in requestedPermissions) {
            ReportItem("No internet access", ReportItem.Level.WARNING, "This copy of the app CAN use the internet. It's not a genuine Project Vault build.")
        } else {
            ReportItem("No internet access", ReportItem.Level.GOOD, "The app has no internet permission, so it can't send anything anywhere. Checked just now from Android's own records.")
        }

    fun androidBackup(allowBackupFlag: Boolean): ReportItem =
        if (allowBackupFlag) ReportItem("Not in Android cloud backup", ReportItem.Level.WARNING, "Android could copy this app's data to the cloud. It's not a genuine Project Vault build.")
        else ReportItem("Not in Android cloud backup", ReportItem.Level.GOOD, "Android never copies the vault to Google's cloud backup or to a new phone. Only your own encrypted backups leave the phone.")

    fun screenshots(flagSecure: Boolean): ReportItem =
        if (flagSecure) ReportItem("Screenshot protection", ReportItem.Level.GOOD, "Screenshots, screen recording and the recent-apps preview show a blank screen.")
        else ReportItem("Screenshot protection", ReportItem.Level.WARNING, "Screen protection is off: codes could appear in screenshots.")

    fun vault(kdf: KdfSummary?): ReportItem = when {
        kdf == null -> ReportItem("Vault encryption", ReportItem.Level.ADVICE, "Unlock to check.")
        kdf.meetsCurrentDefault -> ReportItem("Vault encryption", ReportItem.Level.GOOD, "AES-256-GCM. Your master password is protected by Argon2id (${kdf.memoryMiB} MiB, ${kdf.passes} passes).")
        else -> ReportItem("Vault encryption", ReportItem.Level.ADVICE, "AES-256-GCM, but your password protection uses older settings (Argon2id ${kdf.memoryMiB} MiB, ${kdf.passes} passes). Change your master password to upgrade it.")
    }

    fun biometric(enabled: Boolean, key: BiometricKeys.KeyDescription?): ReportItem = when {
        !enabled -> ReportItem("Fingerprint / face unlock", ReportItem.Level.GOOD, "Off. Only your master password opens the vault.")
        key == null -> ReportItem("Fingerprint / face unlock", ReportItem.Level.ADVICE, "On, but the key couldn't be inspected.")
        key.strongBox == true -> ReportItem("Fingerprint / face unlock", ReportItem.Level.GOOD, "On. The key is in the separate StrongBox security chip and needs a strong biometric every time.")
        key.inSecureHardware -> ReportItem("Fingerprint / face unlock", ReportItem.Level.GOOD, "On. The key is in secure hardware (TEE) and needs a strong biometric every time.")
        else -> ReportItem("Fingerprint / face unlock", ReportItem.Level.ADVICE, "On, but this phone keeps the key in software only. It's safer to turn this off and use only your password.")
    }

    /** [vaultChangedAt] and [lastBackupAt] are epoch seconds; 0 = never. */
    fun backup(accountCount: Int, lastBackupAt: Long, vaultChangedAt: Long, now: Long): ReportItem = when {
        accountCount == 0 -> ReportItem("Backup", ReportItem.Level.ADVICE, "No accounts yet. Back up once you've added some.")
        lastBackupAt == 0L -> ReportItem("Backup", ReportItem.Level.WARNING, "No backup yet. If this phone is lost or blocked, your accounts are gone. Make one in Backup & restore.")
        vaultChangedAt > lastBackupAt -> ReportItem("Backup", ReportItem.Level.ADVICE, "Your accounts changed after your last backup (${daysAgo(lastBackupAt, now)}). Make a fresh one.")
        else -> ReportItem("Backup", ReportItem.Level.GOOD, "Your last backup (${daysAgo(lastBackupAt, now)}) includes every change.")
    }

    fun autoLock(timeout: LockTimeout): ReportItem =
        if (timeout == LockTimeout.IMMEDIATE) ReportItem("Auto-lock", ReportItem.Level.GOOD, "Locks as soon as you leave the app.")
        else ReportItem("Auto-lock", ReportItem.Level.ADVICE, "Locks ${timeout.label.removePrefix("After ")} after you leave the app. \"Immediately\" is safest.")

    private fun daysAgo(then: Long, now: Long): String {
        val days = ((now - then).coerceAtLeast(0) / 86_400)
        return when (days) { 0L -> "today"; 1L -> "yesterday"; else -> "$days days ago" }
    }
}
