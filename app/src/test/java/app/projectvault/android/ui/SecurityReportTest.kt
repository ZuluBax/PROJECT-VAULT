package app.projectvault.android.ui

import app.projectvault.android.data.LockTimeout
import app.projectvault.android.keystore.BiometricKeys
import app.projectvault.android.keystore.IntegrityVerdict
import app.projectvault.android.security.ReportItem.Level
import app.projectvault.android.security.SecurityReport
import app.projectvault.android.vault.KdfSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityReportTest {
    @Test fun integrity() {
        assertEquals(Level.GOOD, SecurityReport.integrity(IntegrityVerdict.Trusted(false, true)).level)
        assertEquals("Passed. This phone runs official, verified software with a locked bootloader, confirmed by its security chip.",
            SecurityReport.integrity(IntegrityVerdict.Trusted(false, true)).detail)
        assertTrue(SecurityReport.integrity(IntegrityVerdict.Trusted(true, false)).detail.startsWith("Passed. This phone runs a custom system"))
        assertEquals(Level.WARNING, SecurityReport.integrity(IntegrityVerdict.Untrusted(IntegrityVerdict.Reason.BOOTLOADER_UNLOCKED)).level)
        assertEquals(Level.ADVICE, SecurityReport.integrity(null).level)
    }

    /** The report must catch the case the build gate is meant to prevent, not just repeat "good". */
    @Test fun internetPermissionIsReportedIfPresent() {
        assertEquals(Level.GOOD, SecurityReport.internet(listOf("android.permission.CAMERA", "android.permission.USE_BIOMETRIC")).level)
        assertEquals(Level.WARNING, SecurityReport.internet(listOf("android.permission.CAMERA", "android.permission.INTERNET")).level)
    }

    @Test fun backupFlagAndScreenshots() {
        assertEquals(Level.GOOD, SecurityReport.androidBackup(allowBackupFlag = false).level)
        assertEquals(Level.WARNING, SecurityReport.androidBackup(allowBackupFlag = true).level)
        assertEquals(Level.GOOD, SecurityReport.screenshots(flagSecure = true).level)
        assertEquals(Level.WARNING, SecurityReport.screenshots(flagSecure = false).level)
    }

    @Test fun vaultStrength() {
        assertEquals(Level.GOOD, SecurityReport.vault(KdfSummary(64, 2, true)).level)
        val weak = SecurityReport.vault(KdfSummary(32, 1, false))
        assertEquals(Level.ADVICE, weak.level)
        assertTrue(weak.detail.contains("Change your master password"))
    }

    @Test fun biometric() {
        assertEquals(Level.GOOD, SecurityReport.biometric(false, null).level)
        val strongBox = BiometricKeys.KeyDescription(true, true, true, true, true, true)
        val software = BiometricKeys.KeyDescription(true, true, true, true, false, false)
        assertTrue(SecurityReport.biometric(true, strongBox).detail.contains("dedicated security chip"))
        assertEquals(Level.ADVICE, SecurityReport.biometric(true, software).level)
    }

    @Test fun backupFreshness() {
        val now = 2_000_000_000L
        assertEquals(Level.ADVICE, SecurityReport.backup(0, 0, 0, now).level)
        assertEquals(Level.WARNING, SecurityReport.backup(3, 0, now - 10, now).level)
        assertEquals(Level.ADVICE, SecurityReport.backup(3, now - 86_400 * 3, now - 60, now).level) // changed after backup
        val fresh = SecurityReport.backup(3, now - 60, now - 120, now)
        assertEquals(Level.GOOD, fresh.level)
        assertTrue(fresh.detail.contains("today"))
    }

    @Test fun autoLock() {
        assertEquals(Level.GOOD, SecurityReport.autoLock(LockTimeout.IMMEDIATE).level)
        assertEquals(Level.ADVICE, SecurityReport.autoLock(LockTimeout.MINUTES_5).level)
        // Reads as a sentence (it once said "Locks after 1 minute of leaving the app").
        assertTrue(SecurityReport.autoLock(LockTimeout.MINUTE_1).detail.startsWith("Locks 1 minute after you leave the app."))
    }
}
