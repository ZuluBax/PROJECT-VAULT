package app.projectvault.android.keystore

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real key attestation on the device. Safe on the owner's phone: separate test package, throwaway key. */
@RunWith(AndroidJUnit4::class)
class DeviceIntegrityTest {
    private fun isEmulator() = Build.FINGERPRINT.contains("generic") || Build.PRODUCT.startsWith("sdk_gphone") || Build.HARDWARE.contains("ranchu")

    @Test fun verdictMatchesTheDevice() {
        val start = System.nanoTime()
        val verdict = DeviceIntegrity("projectvault.attestation.test").check()
        Log.i("PVBench", "integrity verdict=$verdict ms=${(System.nanoTime() - start) / 1_000_000}")
        if (isEmulator()) {
            // Emulators can't prove anything in hardware: the release app must refuse them.
            assertTrue("emulator should be untrusted, got $verdict", verdict is IntegrityVerdict.Untrusted)
        } else {
            // A stock, locked phone (the owner's Pixel) must pass, or the release app would lock its owner out.
            assertTrue("real locked phone should be trusted, got $verdict", verdict is IntegrityVerdict.Trusted)
        }
    }
}
