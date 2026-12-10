package app.projectvault.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.Totp
import app.projectvault.android.totp.TotpParameters
import app.projectvault.android.vault.VaultBackup
import app.projectvault.android.vault.VaultManager
import app.projectvault.android.vault.VaultStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §7 / Phase 6 "test recovery on another device". Opt-in, in two halves on two devices:
 *   device A: -e crossDevice export   (writes files/cross-device.pvbak, production Argon2 settings)
 *   copy the file to device B's app files folder
 *   device B: -e crossDevice import   (restores into a different vault with a different master password)
 * Uses only the public example key; no real secrets.
 */
@RunWith(AndroidJUnit4::class)
class CrossDeviceBackupTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val mode get() = InstrumentationRegistry.getArguments().getString("crossDevice")
    private val backupPassword = "cross device backup pass"
    private val secret = Base32.decode(TEST_SECRET)
    private val expected = listOf(
        Triple("Example Bank", OtpAlgorithm.SHA1, 30),
        Triple("Café 銀行", OtpAlgorithm.SHA256, 60),
        Triple("Third Co", OtpAlgorithm.SHA512, 30),
    )

    @Test fun exportOnThisDevice() {
        assumeTrue(mode == "export")
        val dir = File(context.filesDir, "xdev-a").apply { deleteRecursively() }
        val bytes = VaultManager(VaultStore(dir)).create("device A master password").use { s ->
            expected.forEach { (issuer, alg, period) -> s.add(ProvisioningData(issuer, "user", TotpParameters(secret, alg, 6, period))) }
            s.exportBackup(backupPassword)
        }
        File(context.filesDir, "cross-device.pvbak").writeBytes(bytes)
        dir.deleteRecursively()
    }

    @Test fun importOnThisDevice() {
        assumeTrue(mode == "import")
        val bytes = File(context.filesDir, "cross-device.pvbak").readBytes()
        val dir = File(context.filesDir, "xdev-b").apply { deleteRecursively() }
        VaultManager(VaultStore(dir)).create("device B different password").use { s ->
            VaultBackup.read(bytes, backupPassword).use { s.restore(it) }
        }
        VaultManager(VaultStore(dir)).unlock("device B different password").use { s ->
            assertEquals(expected.map { it.first }, s.accounts.map { it.issuer })
            expected.forEachIndexed { i, (_, alg, period) -> assertEquals(TotpParameters(secret, alg, 6, period), s.accounts[i].totp) }
            // Codes at a fixed time, computed independently in Python (hmac) on 2026-12-10.
            assertEquals("324550", Totp.generate(s.accounts[0].totp, 1_700_000_000))
            assertEquals("205722", Totp.generate(s.accounts[1].totp, 1_700_000_000))
            assertEquals("045688", Totp.generate(s.accounts[2].totp, 1_700_000_000))
        }
        dir.deleteRecursively()
    }
}
