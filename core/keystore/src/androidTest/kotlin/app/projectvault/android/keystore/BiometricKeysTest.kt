package app.projectvault.android.keystore

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.InvalidAlgorithmParameterException
import java.security.KeyStore
import javax.crypto.SecretKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on a real phone with a fingerprint enrolled. Skipped (not failed) on devices without one,
 * e.g. the emulators, because Android refuses to create a biometric-bound key there.
 */
@RunWith(AndroidJUnit4::class)
class BiometricKeysTest {
    private val keys = BiometricKeys("projectvault.test.biometric")
    private var strongBox = false

    @Before fun setUp() {
        strongBox = try {
            keys.createKey()
        } catch (e: InvalidAlgorithmParameterException) {
            assumeTrue("no strong biometric enrolled on this device: ${e.message}", false)
            false
        } catch (e: IllegalStateException) {
            assumeTrue("no secure lock screen on this device: ${e.message}", false)
            false
        }
    }

    @After fun tearDown() = keys.deleteKey()

    @Test fun keyHasTheSecuritySettingsWeAskedFor() {
        val d = keys.describeKey()!!
        assertTrue("auth required", d.authRequired)
        assertTrue("auth on every use", d.authPerUse)
        assertTrue("invalidated by new enrolment", d.invalidatedByEnrollment)
        if (d.strongBiometricOnly != null) assertTrue("strong biometrics only", d.strongBiometricOnly!!)
        // Emulators have a software-only Keystore; real phones (Android 10+ with fingerprint) have a TEE.
        // The app reports which (Security centre), so only real hardware must pass this line.
        if (!isEmulator()) assertTrue("inside secure hardware", d.inSecureHardware)
        if (d.strongBox != null) assertEquals("reported StrongBox matches", strongBox, d.strongBox)
        android.util.Log.i("PVBench", "biometric key: strongBox=$strongBox inSecureHardware=${d.inSecureHardware}")
    }

    @Test fun keyCannotBeExported() {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = ks.getKey("projectvault.test.biometric", null) as SecretKey
        assertNull("raw key bytes must not be readable", key.encoded)
    }

    /** Without a fingerprint scan the key must refuse to encrypt anything. */
    @Test fun unusableWithoutBiometricAuthentication() {
        val result = keys.cipherForEncryption()
        assertTrue(result is BiometricKeys.CipherResult.Ready)
        val cipher = (result as BiometricKeys.CipherResult.Ready).cipher
        val refused = runCatching { cipher.doFinal(ByteArray(32)) }.isFailure
        assertTrue("encryption without authentication must fail", refused)
    }

    @Test fun keystoreChoosesTheIv() {
        val a = (keys.cipherForEncryption() as BiometricKeys.CipherResult.Ready).cipher.iv
        val b = (keys.cipherForEncryption() as BiometricKeys.CipherResult.Ready).cipher.iv
        assertEquals(12, a.size)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test fun deletedKeyReportsMissing() {
        keys.deleteKey()
        assertFalse(keys.hasKey())
        assertEquals(BiometricKeys.CipherResult.Missing, keys.cipherForDecryption(ByteArray(12)))
        assertEquals(BiometricKeys.CipherResult.Missing, keys.cipherForEncryption())
    }

    private fun isEmulator(): Boolean =
        android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.PRODUCT.startsWith("sdk_gphone") ||
            android.os.Build.HARDWARE.contains("ranchu")
}
