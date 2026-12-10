package app.projectvault.android.totp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TotpTest {
    private val sha1Key = "12345678901234567890".toByteArray()
    private val sha256Key = "12345678901234567890123456789012".toByteArray()
    private val sha512Key = "1234567890123456789012345678901234567890123456789012345678901234".toByteArray()

    /** RFC 6238 Appendix B (8 digits, 30 s), cross-checked with Python's hmac on 2026-12-10. */
    private val rfc6238 = listOf(
        Triple(59L, "94287082", Pair("46119246", "90693936")),
        Triple(1111111109L, "07081804", Pair("68084774", "25091201")),
        Triple(1111111111L, "14050471", Pair("67062674", "99943326")),
        Triple(1234567890L, "89005924", Pair("91819424", "93441116")),
        Triple(2000000000L, "69279037", Pair("90698825", "38618901")),
        Triple(20000000000L, "65353130", Pair("77737706", "47863826")), // needs a 64-bit counter
    )

    @Test fun rfc6238_sha1() = rfc6238.forEach { (t, sha1, _) ->
        assertEquals("t=$t", sha1, Totp.generate(TotpParameters(sha1Key, OtpAlgorithm.SHA1, 8, 30), t))
    }

    @Test fun rfc6238_sha256() = rfc6238.forEach { (t, _, other) ->
        assertEquals("t=$t", other.first, Totp.generate(TotpParameters(sha256Key, OtpAlgorithm.SHA256, 8, 30), t))
    }

    @Test fun rfc6238_sha512() = rfc6238.forEach { (t, _, other) ->
        assertEquals("t=$t", other.second, Totp.generate(TotpParameters(sha512Key, OtpAlgorithm.SHA512, 8, 30), t))
    }

    /** RFC 4226 Appendix D: HOTP, SHA-1, 6 digits, counters 0..9. */
    @Test fun rfc4226_hotp() {
        val expected = listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
        expected.forEachIndexed { counter, code ->
            assertEquals("counter=$counter", code, Totp.hotp(sha1Key, counter.toLong(), OtpAlgorithm.SHA1, 6))
        }
    }

    /** Extra cases (6 digits, 15/60 s periods) computed independently with Python's hmac. Secret = Base32 "JBSWY3DPEHPK3PXP". */
    @Test fun independentReferenceVectors() {
        val secret = Base32.decode("JBSWY3DPEHPK3PXP")
        val cases = listOf(
            listOf(OtpAlgorithm.SHA1, 0L, 30, 6, "282760"),
            listOf(OtpAlgorithm.SHA1, 1700000000L, 30, 6, "324550"),
            listOf(OtpAlgorithm.SHA1, 1700000000L, 60, 6, "508648"),
            listOf(OtpAlgorithm.SHA1, 1700000000L, 60, 8, "19508648"),
            listOf(OtpAlgorithm.SHA1, 4102444800L, 15, 6, "072806"), // leading zero kept
            listOf(OtpAlgorithm.SHA256, 0L, 30, 6, "023015"),
            listOf(OtpAlgorithm.SHA256, 1700000000L, 30, 6, "049486"),
            listOf(OtpAlgorithm.SHA256, 1700000000L, 60, 6, "205722"),
            listOf(OtpAlgorithm.SHA256, 1700000000L, 60, 8, "71205722"),
            listOf(OtpAlgorithm.SHA256, 4102444800L, 15, 6, "845397"),
            listOf(OtpAlgorithm.SHA512, 0L, 30, 6, "582788"),
            listOf(OtpAlgorithm.SHA512, 1700000000L, 30, 6, "045688"),
            listOf(OtpAlgorithm.SHA512, 1700000000L, 60, 6, "721347"),
            listOf(OtpAlgorithm.SHA512, 1700000000L, 60, 8, "25721347"),
            listOf(OtpAlgorithm.SHA512, 4102444800L, 15, 6, "569260"),
        )
        for ((alg, t, period, digits, code) in cases) {
            val params = TotpParameters(secret, alg as OtpAlgorithm, digits as Int, period as Int)
            assertEquals("$alg t=$t p=$period d=$digits", code, Totp.generate(params, t as Long))
        }
    }

    @Test fun counterAndCountdown() {
        assertEquals(0L, Totp.counterAt(0, 30))
        assertEquals(0L, Totp.counterAt(29, 30))
        assertEquals(1L, Totp.counterAt(30, 30))
        assertEquals(666666666L, Totp.counterAt(20000000000L, 30))
        assertEquals(30, Totp.secondsRemaining(0, 30))
        assertEquals(1, Totp.secondsRemaining(29, 30))
        assertEquals(30, Totp.secondsRemaining(30, 30))
        assertEquals(45, Totp.secondsRemaining(75, 60))
    }

    /** A clock set before 1970 must not produce codes from a negative counter. */
    @Test fun negativeTimeIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { Totp.counterAt(-1, 30) }
        assertThrows(IllegalArgumentException::class.java) {
            Totp.generate(TotpParameters(sha1Key), -1)
        }
    }

    @Test fun codeChangesBetweenTimeSteps() {
        val p = TotpParameters(sha1Key)
        assertEquals(Totp.generate(p, 30), Totp.generate(p, 59))
        assert(Totp.generate(p, 59) != Totp.generate(p, 60))
    }
}
