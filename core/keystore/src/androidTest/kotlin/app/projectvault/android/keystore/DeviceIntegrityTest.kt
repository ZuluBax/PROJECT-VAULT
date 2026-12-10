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
    private fun prop(n: String) = try { Runtime.getRuntime().exec(arrayOf("getprop", n)).inputStream.bufferedReader().readText().trim() } catch (_: Exception) { "" }
    private fun isEmulator() = Build.FINGERPRINT.contains("generic") || Build.PRODUCT.startsWith("sdk_gphone") || Build.HARDWARE.contains("ranchu")
    private fun stockLockedDevice() = !isEmulator() && prop("ro.boot.flash.locked") == "1" &&
        prop("ro.boot.verifiedbootstate").lowercase() == "green" && prop("ro.boot.vbmeta.device_state").lowercase() != "unlocked"

    @Test fun verdictMatchesTheDevice() {
        val start = System.nanoTime()
        val verdict = DeviceIntegrity("projectvault.attestation.test").check()
        Log.i("PVBench", "integrity verdict=$verdict ms=${(System.nanoTime() - start) / 1_000_000}")
        if (stockLockedDevice()) {
            // A stock, locked phone (e.g. the owner's Pixel) must pass, or the release app would lock its owner out.
            assertTrue("real locked phone should be trusted, got $verdict", verdict is IntegrityVerdict.Trusted)
        } else {
            // Emulator or rooted/unlocked device: can't prove hardware integrity, so the app must refuse it.
            assertTrue("untrusted device expected, got $verdict", verdict is IntegrityVerdict.Untrusted)
        }
    }
}
