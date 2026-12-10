package app.projectvault.android.vault

import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class BackupTest {
    private val fast = Argon2Params(64, 1, 1)
    private val master = "correct horse battery staple"
    private val backupPw = "a different backup pass phrase"
    private val secretText = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP"
    private lateinit var dirA: File
    private lateinit var dirB: File

    @Before fun setUp() { dirA = Files.createTempDirectory("bk-a").toFile(); dirB = Files.createTempDirectory("bk-b").toFile() }
    @After fun tearDown() { dirA.deleteRecursively(); dirB.deleteRecursively() }

    private fun vaultA() = VaultManager(VaultStore(dirA), fast)
    private fun vaultB() = VaultManager(VaultStore(dirB), fast)
    private fun data(issuer: String, alg: OtpAlgorithm = OtpAlgorithm.SHA1) = ProvisioningData(issuer, "user", TotpParameters(Base32.decode(secretText), alg, 8, 60))

    private fun backupOfA(): ByteArray = vaultA().create(master).use { s ->
        s.add(data("Example Bank"))
        s.add(data("Café 銀行", OtpAlgorithm.SHA512))
        s.update(s.accounts[1].id, "Café 銀行", "user", 6)
        s.exportBackup(backupPw, fast)
    }

    /** Spec §7: restore on "another device" = a different vault with a different key and password. */
    @Test fun restoreIntoAnotherVault() {
        val backup = backupOfA()
        vaultB().create("other master password").use { s ->
            s.add(data("Will be replaced"))
            VaultBackup.read(backup, backupPw).use { contents ->
                assertEquals(listOf("Example Bank", "Café 銀行"), contents.accounts.map { it.issuer })
                assertTrue(contents.createdAtEpochSeconds > 1_700_000_000)
                s.restore(contents)
            }
            assertEquals(listOf("Example Bank", "Café 銀行"), s.accounts.map { it.issuer })
            // The backup contents are wiped on close: the restored accounts must hold their own copies.
            assertEquals(TotpParameters(Base32.decode(secretText), OtpAlgorithm.SHA512, 8, 60), s.accounts[1].totp)
        }
        vaultB().unlock("other master password").use { s ->
            assertEquals(listOf("Example Bank", "Café 銀行"), s.accounts.map { it.issuer })
            assertEquals(TotpParameters(Base32.decode(secretText), OtpAlgorithm.SHA512, 8, 60), s.accounts[1].totp)
            assertEquals(6, s.accounts[1].colour)
        }
    }

    @Test fun wrongBackupPasswordRejected() {
        val backup = backupOfA()
        assertThrows(WrongPasswordException::class.java) { VaultBackup.read(backup, master) }
        assertThrows(WrongPasswordException::class.java) { VaultBackup.read(backup, "") }
    }

    @Test fun nothingReadableInBackup() {
        val text = String(backupOfA(), Charsets.ISO_8859_1)
        for (needle in listOf("Example Bank", "user", secretText, master, backupPw)) assertFalse(needle, text.contains(needle))
    }

    @Test fun everyByteIsProtected() {
        val backup = backupOfA()
        for (i in backup.indices) {
            val bad = backup.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            try {
                VaultBackup.read(bad, backupPw).close()
                fail("tampered byte $i accepted")
            } catch (_: VaultException) { /* expected */ }
        }
    }

    @Test fun truncatedOrPaddedRejected() {
        val backup = backupOfA()
        for (len in 0 until backup.size) assertThrows("len $len", VaultException::class.java) { VaultBackup.read(backup.copyOf(len), backupPw) }
        assertThrows(VaultCorruptedException::class.java) { VaultBackup.read(backup + 0, backupPw) }
    }

    /** A vault file, a random file or a huge file is refused before any password work. */
    @Test fun notABackupRefused() {
        vaultB().create(master).close()
        assertThrows(NotABackupException::class.java) { VaultBackup.read(File(dirB, "vault.pv").readBytes(), master) }
        assertThrows(NotABackupException::class.java) { VaultBackup.read("hello".toByteArray(), backupPw) }
        assertThrows(NotABackupException::class.java) { VaultBackup.read(ByteArray(VaultBackup.MAX_SIZE + 1), backupPw) }
        assertTrue(VaultBackup.looksLikeBackup(backupOfA()))
        assertFalse(VaultBackup.looksLikeBackup("hello".toByteArray()))
    }

    @Test fun absurdKdfSettingsRefusedQuickly() {
        val backup = backupOfA()
        val bad = backup.copyOf().also { it[7] = 0x40 } // memory field (big-endian u32 after magic, version, argon byte) -> ~1 GiB+
        val start = System.nanoTime()
        assertThrows(VaultException::class.java) { VaultBackup.read(bad, backupPw) }
        assertTrue((System.nanoTime() - start) < 1_000_000_000)
    }

    @Test fun backupPasswordRules() {
        vaultA().create(master).use { s ->
            assertThrows(BackupPasswordSameAsMasterException::class.java) { s.exportBackup(master, fast) }
            assertThrows(PasswordPolicyException::class.java) { s.exportBackup("too short", fast) }
        }
    }

    @Test fun freshSaltAndNonceEveryExport() {
        vaultA().create(master).use { s ->
            s.add(data("X"))
            val a = s.exportBackup(backupPw, fast)
            val b = s.exportBackup(backupPw, fast)
            // Salt sits after "PVBK" | u16 version | u8 argon | u32 memory | u8 iterations | u8 lanes | u8 saltLen.
            fun salt(x: ByteArray) = x.copyOfRange(14, 14 + x[13].toInt())
            assertEquals(32, salt(a).size)
            assertFalse("salt reused", salt(a).contentEquals(salt(b)))
            fun nonce(x: ByteArray) = x.copyOfRange(14 + x[13].toInt(), 14 + x[13].toInt() + 12)
            assertFalse("nonce reused", nonce(a).contentEquals(nonce(b)))
        }
    }

    /** Spec §7.2: a failed restore must never corrupt the existing vault. */
    @Test fun failedRestoreLeavesVaultIntact() {
        val backup = backupOfA()
        val store = VaultStore(dirB)
        VaultManager(store, fast).create("other master password").use { s ->
            s.add(data("Keep me"))
            val before = File(dirB, "vault.pv").readBytes()
            store.beforeCommit = { throw IllegalStateException("simulated crash") }
            VaultBackup.read(backup, backupPw).use { c -> assertThrows(IllegalStateException::class.java) { s.restore(c) } }
            assertEquals(listOf("Keep me"), s.accounts.map { it.issuer })
            assertArrayEquals(before, File(dirB, "vault.pv").readBytes())
        }
        vaultB().unlock("other master password").use { assertEquals(listOf("Keep me"), it.accounts.map { a -> a.issuer }) }
    }

    @Test fun closingContentsWipesSecrets() {
        val c = VaultBackup.read(backupOfA(), backupPw)
        val account = c.accounts[0]
        c.close()
        assertArrayEquals(ByteArray(20), account.totp.secretCopy())
    }

    @Test fun emptyVaultBacksUpAndRestores() {
        val backup = vaultA().create(master).use { it.exportBackup(backupPw, fast) }
        VaultBackup.read(backup, backupPw).use { assertEquals(0, it.accounts.size) }
    }
}
