package app.projectvault.android.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalStdlibApi::class)
class Argon2idTest {
    /** RFC 9106 section 5.3 (tag confirmed against rfc-editor.org text on 2026-12-10). */
    @Test fun rfc9106Vector() {
        val tag = Argon2id.deriveRaw(
            password = ByteArray(32) { 1 }, salt = ByteArray(16) { 2 },
            params = Argon2Params(memoryKiB = 32, iterations = 3, parallelism = 4),
            secret = ByteArray(8) { 3 }, ad = ByteArray(12) { 4 }, length = 32,
        )
        assertEquals("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", tag.toHexString())
    }

    /** Computed independently with argon2-cffi 25.1.0 (the reference C implementation). */
    @Test fun independentReferenceVectors() {
        val cases = listOf(
            listOf("correct horse battery staple".toByteArray(), "0123456789abcdef0123456789abcdef".toByteArray(), Argon2Params(64, 3, 1), "bd04a5909696345241ad59e2ae415ba718a7d32c0fedda1553765e200c4b363d"),
            listOf("password".toByteArray(), "somesaltsomesalt".toByteArray(), Argon2Params(256, 2, 2), "c112d2ee6b9d514413f806243187952186e8f19cacab80f20a823d549f111d2c"),
            listOf("70c3a4737377c3b6726420e29c93".hexToByteArray(), ByteArray(16) { it.toByte() }, Argon2Params(8, 1, 1), "526de73dc8b75fa3454317e05d33f741f607b8bdd63a56ff4012f542e7d90b97"),
        )
        for ((pw, salt, params, expected) in cases) {
            assertEquals(expected as String, Argon2id.deriveKey(pw as ByteArray, salt as ByteArray, params as Argon2Params).toHexString())
        }
    }

    @Test fun differentSaltOrPasswordGivesDifferentKey() {
        val p = Argon2Params(64, 1, 1)
        val a = Argon2id.deriveKey("pw".toByteArray(), ByteArray(32) { 1 }, p)
        assertFalse(a.contentEquals(Argon2id.deriveKey("pw".toByteArray(), ByteArray(32) { 2 }, p)))
        assertFalse(a.contentEquals(Argon2id.deriveKey("pX".toByteArray(), ByteArray(32) { 1 }, p)))
        assertArrayEquals(a, Argon2id.deriveKey("pw".toByteArray(), ByteArray(32) { 1 }, p))
    }

    /** Threat model R5: a crafted file must not be able to make us allocate gigabytes or loop forever. */
    @Test fun outOfRangeSettingsRefusedBeforeRunning() {
        val salt = ByteArray(32)
        for (bad in listOf(Argon2Params(4, 1, 1), Argon2Params(2 * 1024 * 1024, 1, 1), Argon2Params(64, 0, 1), Argon2Params(64, 17, 1), Argon2Params(64, 1, 0), Argon2Params(64, 1, 9))) {
            assertFalse(bad.toString(), bad.isWithinLimits())
            assertThrows(bad.toString(), KdfParametersRejectedException::class.java) { Argon2id.deriveKey("pw".toByteArray(), salt, bad) }
        }
        assertTrue(Argon2Params.DEFAULT.isWithinLimits())
    }

    @Test fun shortSaltRefused() {
        assertThrows(IllegalArgumentException::class.java) { Argon2id.deriveKey("pw".toByteArray(), ByteArray(15), Argon2Params(64, 1, 1)) }
    }

    @Test fun defaultsMeetSpecFloor() {
        assertTrue("spec §3.3: about 64 MiB or more", Argon2Params.DEFAULT.memoryKiB >= 64 * 1024)
    }
}
