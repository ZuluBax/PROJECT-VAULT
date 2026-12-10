package app.projectvault.android.totp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class TotpParametersTest {
    private val secret = "12345678901234567890".toByteArray()

    @Test fun defaultsMatchSpec() {
        val p = TotpParameters(secret)
        assertEquals(OtpAlgorithm.SHA1, p.algorithm)
        assertEquals(6, p.digits)
        assertEquals(30, p.periodSeconds)
    }

    /** Threat model R11: printing parameters (e.g. in a log or crash) must not reveal the secret. */
    @Test fun toStringNeverContainsSecret() {
        val text = TotpParameters(secret).toString() + ProvisioningData("Example", "alice", TotpParameters(secret)).toString()
        assertFalse(text.contains("1234567890"))
        assertFalse(text.contains("GEZDGNBVGY3TQOJQ")) // Base32 form of the same secret
        assertFalse(text.contains(secret.contentToString()))
    }

    @Test fun secretIsDefensivelyCopied() {
        val input = secret.copyOf()
        val p = TotpParameters(input)
        input.fill(0)
        assertArrayEquals(secret, p.secretCopy())
        p.secretCopy().fill(0)
        assertArrayEquals(secret, p.secretCopy())
    }

    @Test fun wipeZeroesSecret() {
        val p = TotpParameters(secret)
        p.wipe()
        assertArrayEquals(ByteArray(secret.size), p.secretCopy())
    }

    @Test fun limitsEnforced() {
        assertThrows(IllegalArgumentException::class.java) { TotpParameters(ByteArray(9) { 1 }) }
        assertThrows(IllegalArgumentException::class.java) { TotpParameters(ByteArray(129) { 1 }) }
        assertThrows(IllegalArgumentException::class.java) { TotpParameters(secret, digits = 7) }
        assertThrows(IllegalArgumentException::class.java) { TotpParameters(secret, periodSeconds = 0) }
        assertThrows(IllegalArgumentException::class.java) { TotpParameters(secret, periodSeconds = 301) }
        TotpParameters(ByteArray(10) { 1 }, digits = 8, periodSeconds = 10) // edges are allowed
        TotpParameters(ByteArray(128) { 1 }, periodSeconds = 300)
    }

    @Test fun equalityComparesSecretContent() {
        assertEquals(TotpParameters(secret), TotpParameters(secret.copyOf()))
        assert(TotpParameters(secret) != TotpParameters(secret, OtpAlgorithm.SHA256))
    }
}
