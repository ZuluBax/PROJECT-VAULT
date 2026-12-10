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

class VaultTest {
    /** Cheap Argon2 settings so hundreds of unlocks run quickly. Production settings are tested on the phone. */
    private val fast = Argon2Params(memoryKiB = 64, iterations = 1, parallelism = 1)
    private val password = "correct horse battery staple"
    private val secretText = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP"
    private val secret = Base32.decode(secretText)
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("vault-test").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun manager() = VaultManager(VaultStore(dir), fast)
    private fun data(issuer: String = "Example Bank", account: String = "alice@example.com", alg: OtpAlgorithm = OtpAlgorithm.SHA1) =
        ProvisioningData(issuer, account, TotpParameters(secret, alg, 6, 30))
    private fun fileBytes() = File(dir, "vault.pv").readBytes()

    // ---- basics -------------------------------------------------------------------------------

    @Test fun createAddReopen() {
        manager().create(password).use { s ->
            s.add(data())
            s.add(data("Café 銀行", "bob", OtpAlgorithm.SHA512))
        }
        manager().unlock(password).use { s ->
            assertEquals(listOf("Example Bank", "Café 銀行"), s.accounts.map { it.issuer })
            assertEquals(TotpParameters(secret, OtpAlgorithm.SHA512, 6, 30), s.accounts[1].totp)
            assertEquals(36, s.accounts[0].id.length) // random UUID
        }
    }

    @Test fun removePersists() {
        val id = manager().create(password).use { s -> s.add(data()); s.add(data("Other")).id }
        manager().unlock(password).use { it.remove(id) }
        manager().unlock(password).use { assertEquals(listOf("Example Bank"), it.accounts.map { a -> a.issuer }) }
    }

    @Test fun cannotCreateTwiceOrUnlockNothing() {
        assertThrows(NoVaultException::class.java) { manager().unlock(password) }
        manager().create(password).close()
        assertThrows(VaultAlreadyExistsException::class.java) { manager().create(password) }
    }

    @Test fun passwordPolicy() {
        assertThrows(PasswordPolicyException::class.java) { manager().create("elevenchars") }
        assertFalse(File(dir, "vault.pv").exists())
        // Weak/common passwords are rejected by the core, not just the UI.
        assertThrows(WeakPasswordException::class.java) { manager().create("password1234") }
        assertThrows(WeakPasswordException::class.java) { manager().create("aaaaaaaaaaaa") }
        assertFalse(File(dir, "vault.pv").exists())
        manager().create("twelve chars here please").close() // a non-common 12+ passphrase is fine
    }

    // ---- R1: unreadable without the password ------------------------------------------------

    @Test fun nothingReadableOnDisk() {
        manager().create(password).use { it.add(data()) }
        val bytes = fileBytes()
        val asText = String(bytes, Charsets.ISO_8859_1)
        for (needle in listOf("Example Bank", "alice@example.com", secretText, password)) {
            assertFalse("'$needle' found in vault file", asText.contains(needle))
        }
        assertFalse("raw secret found", Collections.indexOf(bytes, secret) >= 0)
    }

    @Test fun wrongPasswordRejected() {
        manager().create(password).use { it.add(data()) }
        assertThrows(WrongPasswordException::class.java) { manager().unlock("correct horse battery stapl3") }
        assertThrows(WrongPasswordException::class.java) { manager().unlock("") }
    }

    @Test fun usesConfiguredKdfSettingsAndUniqueSalts() {
        manager().create(password).close()
        val f = VaultFormat.decode(fileBytes())
        assertEquals(fast, f.passwordSlot.params)
        assertEquals(32, f.passwordSlot.salt.size)
        val other = Files.createTempDirectory("vault-test2").toFile()
        try {
            VaultManager(VaultStore(other), fast).create(password).close()
            assertFalse(f.passwordSlot.salt.contentEquals(VaultFormat.decode(File(other, "vault.pv").readBytes()).passwordSlot.salt))
        } finally { other.deleteRecursively() }
        assertEquals(Argon2Params.DEFAULT, Argon2Params(64 * 1024, 2, 1))
    }

    // ---- R4: tampering ------------------------------------------------------------------------

    /** Change every byte of the file in turn: it must be refused every time, cleanly, never half-loaded. */
    @Test fun everyByteIsProtected() {
        manager().create(password).use { it.add(data()) }
        val original = fileBytes()
        for (i in original.indices) {
            val bad = original.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            File(dir, "vault.pv").writeBytes(bad)
            try {
                manager().unlock(password).close()
                fail("tampered byte $i was accepted")
            } catch (_: VaultException) {
                // expected: WrongPassword, Corrupted or UnsupportedVersion, never another exception type
            }
        }
        File(dir, "vault.pv").writeBytes(original)
        manager().unlock(password).use { assertEquals(1, it.accounts.size) }
    }

    @Test fun truncatedOrExtendedFileRefused() {
        manager().create(password).use { it.add(data()) }
        val original = fileBytes()
        for (len in 0 until original.size) {
            File(dir, "vault.pv").writeBytes(original.copyOf(len))
            assertThrows("length $len", VaultException::class.java) { manager().unlock(password) }
        }
        File(dir, "vault.pv").writeBytes(original + byteArrayOf(0))
        assertThrows(VaultCorruptedException::class.java) { manager().unlock(password) }
    }

    /** Swapping in the body from another vault (same password) must fail: the body is bound to its vault id. */
    @Test fun bodyFromAnotherVaultRejected() {
        manager().create(password).use { it.add(data("Mine")) }
        val other = Files.createTempDirectory("vault-test3").toFile()
        try {
            VaultManager(VaultStore(other), fast).create(password).use { it.add(data("Attacker")) }
            val mine = VaultFormat.decode(fileBytes())
            val theirs = VaultFormat.decode(File(other, "vault.pv").readBytes())
            File(dir, "vault.pv").writeBytes(VaultFormat.encode(VaultFile(mine.vaultId, mine.passwordSlot, null, theirs.body)))
            assertThrows(VaultException::class.java) { manager().unlock(password) }
        } finally { other.deleteRecursively() }
    }

    /** R5: a file asking for absurd Argon2 settings is refused without running them. */
    @Test fun absurdKdfSettingsRefusedQuickly() {
        manager().create(password).close()
        val f = VaultFormat.decode(fileBytes())
        val huge = PasswordSlot(Argon2Params(1024 * 1024 * 1024, 16, 1), f.passwordSlot.salt, f.passwordSlot.wrappedDek)
        File(dir, "vault.pv").writeBytes(VaultFormat.encode(VaultFile(f.vaultId, huge, null, f.body)))
        val start = System.nanoTime()
        assertThrows(VaultCorruptedException::class.java) { manager().unlock(password) }
        assertTrue((System.nanoTime() - start) < 1_000_000_000)
    }

    @Test fun unknownFormatVersionReported() {
        manager().create(password).close()
        val bytes = fileBytes().also { it[4] = 0; it[5] = 99 } // version field after "PVLT"
        File(dir, "vault.pv").writeBytes(bytes)
        assertThrows(UnsupportedVaultVersionException::class.java) { manager().unlock(password) }
    }

    // ---- R15: nonces -------------------------------------------------------------------------

    @Test fun everySaveUsesAFreshNonce() {
        val nonces = HashSet<String>()
        manager().create(password).use { s ->
            repeat(200) {
                val id = s.add(data()).id
                nonces += VaultFormat.decode(fileBytes()).body.nonce.joinToString(",")
                s.remove(id)
                nonces += VaultFormat.decode(fileBytes()).body.nonce.joinToString(",")
            }
        }
        assertEquals(400, nonces.size)
    }

    // ---- R16/R17: interrupted writes and password changes --------------------------------------

    @Test fun crashBeforeCommitKeepsOldVault() {
        val store = VaultStore(dir)
        VaultManager(store, fast).create(password).use { s ->
            s.add(data("Kept"))
            store.beforeCommit = { throw IllegalStateException("simulated power cut") }
            assertThrows(IllegalStateException::class.java) { s.add(data("Lost")) }
            assertEquals("memory must match disk", listOf("Kept"), s.accounts.map { it.issuer })
        }
        File(dir, "vault.pv.tmp").writeBytes(byteArrayOf(1, 2, 3)) // a half-written leftover
        manager().unlock(password).use { assertEquals(listOf("Kept"), it.accounts.map { a -> a.issuer }) }
        assertFalse("leftover temp file cleaned up", File(dir, "vault.pv.tmp").exists())
    }

    @Test fun changePassword() {
        manager().create(password).use { s ->
            s.add(data())
            s.changePassword(password, "a brand new pass phrase")
            assertEquals(1, s.accounts.size)
        }
        assertThrows(WrongPasswordException::class.java) { manager().unlock(password) }
        manager().unlock("a brand new pass phrase").use { assertEquals(listOf("Example Bank"), it.accounts.map { a -> a.issuer }) }
    }

    @Test fun changePasswordGetsFreshSalt() {
        manager().create(password).use { s ->
            val before = VaultFormat.decode(fileBytes()).passwordSlot.salt
            s.changePassword(password, "a brand new pass phrase")
            assertFalse(before.contentEquals(VaultFormat.decode(fileBytes()).passwordSlot.salt))
        }
    }

    /** Spec §3.3 / ARCHITECTURE §3.1: a password change writes the app's CURRENT settings, upgrading old ones. */
    @Test fun changePasswordUpgradesKdfSettings() {
        val old = Argon2Params(32, 1, 1)
        val newer = Argon2Params(128, 2, 1)
        VaultManager(VaultStore(dir), old).create(password).close()
        VaultManager(VaultStore(dir), newer).unlock(password).use { it.changePassword(password, "a brand new pass phrase") }
        assertEquals(newer, VaultFormat.decode(fileBytes()).passwordSlot.params)
        VaultManager(VaultStore(dir), newer).unlock("a brand new pass phrase").close()
    }

    @Test fun changePasswordRejectsWeakNewPassword() {
        manager().create(password).use { s ->
            assertThrows(WeakPasswordException::class.java) { s.changePassword(password, "123456789012") }
            assertThrows(WeakPasswordException::class.java) { s.changePassword(password, "qwertyuiop12") } // gitleaks:allow (weak test password)
        }
        manager().unlock(password).close() // unchanged
    }

    @Test fun changePasswordRequiresCurrentPassword() {
        manager().create(password).use { s ->
            val before = fileBytes()
            assertThrows(WrongPasswordException::class.java) { s.changePassword("not the password", "a brand new pass phrase") }
            assertThrows(PasswordPolicyException::class.java) { s.changePassword(password, "short") }
            assertArrayEquals("file untouched", before, fileBytes())
        }
        manager().unlock(password).close()
    }

    @Test fun failedPasswordChangeKeepsOldPassword() {
        val store = VaultStore(dir)
        VaultManager(store, fast).create(password).use { s ->
            store.beforeCommit = { throw IllegalStateException("simulated crash") }
            assertThrows(IllegalStateException::class.java) { s.changePassword(password, "a brand new pass phrase") }
        }
        manager().unlock(password).close()
    }

    @Test fun verifyPassword() {
        manager().create(password).use { s ->
            s.verifyPassword(password)
            assertThrows(WrongPasswordException::class.java) { s.verifyPassword("not the password!") }
        }
    }

    // ---- R24: locking wipes -------------------------------------------------------------------

    @Test fun closeWipesSecretsAndBlocksUse() {
        val s = manager().create(password)
        val account = s.add(data())
        s.close()
        assertTrue(s.isClosed)
        assertArrayEquals(ByteArray(secret.size), account.totp.secretCopy())
        assertThrows(IllegalStateException::class.java) { s.add(data()) }
        assertThrows(IllegalStateException::class.java) { s.accounts }
    }
}

private object Collections {
    fun indexOf(haystack: ByteArray, needle: ByteArray): Int =
        (0..haystack.size - needle.size).firstOrNull { i -> needle.indices.all { haystack[i + it] == needle[it] } } ?: -1
}
