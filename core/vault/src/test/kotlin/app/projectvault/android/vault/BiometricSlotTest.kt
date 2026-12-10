package app.projectvault.android.vault

import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The biometric slot logic, with an ordinary software AES key standing in for the Android Keystore
 * key (which needs a real phone and a finger). The Keystore side is tested on the device.
 */
class BiometricSlotTest {
    private val fast = Argon2Params(64, 1, 1)
    private val password = "correct horse battery staple"
    private lateinit var dir: File
    private var fakeKeystoreKey = ByteArray(32).also { SecureRandom().nextBytes(it) }

    @Before fun setUp() { dir = Files.createTempDirectory("bio-test").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun manager() = VaultManager(VaultStore(dir), fast)
    private fun fileBytes() = File(dir, "vault.pv").readBytes()

    /** Like the Keystore: the cipher picks its own IV. */
    private val keystoreEncrypt = BiometricEncryptor { plaintext, aad ->
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(fakeKeystoreKey, "AES"))
        c.updateAAD(aad)
        val ct = c.doFinal(plaintext)
        EncryptedKey(c.iv, ct)
    }

    private fun keystoreDecrypt(iv: ByteArray) = BiometricDecryptor { ciphertext, aad ->
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(fakeKeystoreKey, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad)
        c.doFinal(ciphertext)
    }

    private fun unlockWithBiometric(): VaultSession {
        val info = manager().biometricSlot()!!
        return manager().unlockWithBiometric(keystoreDecrypt(info.iv))
    }

    private fun createWithAccount() = manager().create(password).use {
        it.add(ProvisioningData("Example Bank", "alice", TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP"))))
    }

    @Test fun enableThenUnlockWithBiometric() {
        createWithAccount()
        assertNull(manager().biometricSlot())
        manager().unlock(password).use { s ->
            assertFalse(s.hasBiometric)
            s.enableBiometric("pv_bio_key_1", keystoreEncrypt)
            assertTrue(s.hasBiometric)
        }
        assertEquals("pv_bio_key_1", manager().biometricSlot()!!.keyAlias)
        unlockWithBiometric().use { assertEquals(listOf("Example Bank"), it.accounts.map { a -> a.issuer }) }
        manager().unlock(password).close() // password still works
    }

    @Test fun passwordChangeKeepsBiometricWorking() {
        createWithAccount()
        manager().unlock(password).use { it.enableBiometric("k", keystoreEncrypt); it.changePassword(password, "a brand new pass phrase") }
        unlockWithBiometric().use { assertEquals(1, it.accounts.size) }
    }

    @Test fun disableRemovesSlotOnly() {
        createWithAccount()
        manager().unlock(password).use { it.enableBiometric("k", keystoreEncrypt); it.disableBiometric(); assertFalse(it.hasBiometric) }
        assertNull(manager().biometricSlot())
        manager().unlock(password).use { assertEquals(1, it.accounts.size) }
    }

    /** Spec §3.2: biometric recovery must never delete or overwrite the password slot. */
    @Test fun invalidatedBiometricKeyLeavesPasswordWorking() {
        createWithAccount()
        manager().unlock(password).use { it.enableBiometric("k", keystoreEncrypt) }
        val passwordSlotBefore = VaultFormat.decode(fileBytes()).passwordSlot
        fakeKeystoreKey = ByteArray(32).also { SecureRandom().nextBytes(it) } // key replaced = old one invalidated
        assertThrows(BiometricSlotFailedException::class.java) { unlockWithBiometric() }
        manager().unlock(password).use { it.disableBiometric() } // the recovery path
        val after = VaultFormat.decode(fileBytes()).passwordSlot
        assertTrue(passwordSlotBefore.salt.contentEquals(after.salt))
        assertTrue(passwordSlotBefore.wrappedDek.ciphertext.contentEquals(after.wrappedDek.ciphertext))
        manager().unlock(password).close()
    }

    /** The stored key name is covered by the slot's AAD: changing it makes the slot fail, not silently use another key. */
    @Test fun tamperedAliasRejected() {
        createWithAccount()
        manager().unlock(password).use { it.enableBiometric("kA", keystoreEncrypt) }
        val f = VaultFormat.decode(fileBytes())
        val renamed = BiometricSlot("kB", f.biometricSlot!!.wrappedDek)
        File(dir, "vault.pv").writeBytes(VaultFormat.encode(VaultFile(f.vaultId, f.passwordSlot, renamed, f.body)))
        assertThrows(BiometricSlotFailedException::class.java) { unlockWithBiometric() }
    }

    @Test fun everyByteOfBiometricVaultProtected() {
        createWithAccount()
        manager().unlock(password).use { it.enableBiometric("k", keystoreEncrypt) }
        val original = fileBytes()
        for (i in original.indices) {
            File(dir, "vault.pv").writeBytes(original.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() })
            val accepted = runCatching {
                val info = manager().biometricSlot() ?: throw VaultCorruptedException("slot gone")
                manager().unlockWithBiometric(keystoreDecrypt(info.iv)).close()
            }.isSuccess
            assertFalse("byte $i accepted", accepted)
        }
    }

    /**
     * Regression (found 2026-12-10): altering the PASSWORD slot's settings must be caught even when
     * unlocking by biometrics, or the password could be silently broken while fingerprint unlock kept working.
     */
    @Test fun passwordSlotTamperDetectedDuringBiometricUnlock() {
        createWithAccount()
        manager().unlock(password).use { it.enableBiometric("k", keystoreEncrypt) }
        val f = VaultFormat.decode(fileBytes())
        val p = f.passwordSlot
        val weakened = PasswordSlot(Argon2Params(p.params.memoryKiB + 256, p.params.iterations, p.params.parallelism), p.salt, p.wrappedDek)
        File(dir, "vault.pv").writeBytes(VaultFormat.encode(VaultFile(f.vaultId, weakened, f.biometricSlot, f.body)))
        assertThrows(VaultCorruptedException::class.java) { unlockWithBiometric() }
    }

    @Test fun noBiometricSlotMeansNoBiometricUnlock() {
        createWithAccount()
        assertThrows(BiometricSlotFailedException::class.java) { manager().unlockWithBiometric(keystoreDecrypt(ByteArray(12))) }
    }

    @Test fun enableRequiresOpenSession() {
        createWithAccount()
        val s = manager().unlock(password)
        s.close()
        assertThrows(IllegalStateException::class.java) { s.enableBiometric("k", keystoreEncrypt) }
    }
}
