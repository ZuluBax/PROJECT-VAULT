package app.projectvault.android.totp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpAuthUriParserTest {
    private val secret = "JBSWY3DPEHPK3PXP"

    private fun valid(uri: String): ProvisioningData {
        val r = OtpAuthUriParser.parse(uri)
        assertTrue("expected valid: $uri -> $r", r is ProvisioningResult.Valid)
        return (r as ProvisioningResult.Valid).data
    }

    private fun errors(uri: String): List<ProvisioningError> {
        val r = OtpAuthUriParser.parse(uri)
        assertTrue("expected invalid: $uri", r is ProvisioningResult.Invalid)
        return (r as ProvisioningResult.Invalid).errors
    }

    /** The example from Google's Key URI Format documentation. */
    @Test fun parsesStandardExample() {
        val d = valid("otpauth://totp/ACME%20Co:john.doe@email.com?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ&issuer=ACME%20Co&algorithm=SHA1&digits=6&period=30")
        assertEquals("ACME Co", d.issuer)
        assertEquals("john.doe@email.com", d.accountName)
        assertEquals(OtpAlgorithm.SHA1, d.parameters.algorithm)
        assertEquals(6, d.parameters.digits)
        assertEquals(30, d.parameters.periodSeconds)
        assertEquals(TotpParameters(Base32.decode("HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ")), d.parameters)
    }

    @Test fun appliesDefaultsWhenOptionalFieldsMissing() {
        val d = valid("otpauth://totp/alice?secret=$secret")
        assertEquals("", d.issuer)
        assertEquals("alice", d.accountName)
        assertEquals(TotpParameters(Base32.decode(secret)), d.parameters)
    }

    @Test fun readsAllSupportedSettings() {
        val d = valid("otpauth://totp/Example:bob?secret=$secret&algorithm=sha512&digits=8&period=60")
        assertEquals(OtpAlgorithm.SHA512, d.parameters.algorithm)
        assertEquals(8, d.parameters.digits)
        assertEquals(60, d.parameters.periodSeconds)
        assertEquals(OtpAlgorithm.SHA256, valid("otpauth://totp/x?secret=$secret&algorithm=SHA256").parameters.algorithm)
    }

    @Test fun issuerParameterWinsOverLabelPrefix() {
        assertEquals("Real", valid("otpauth://totp/Label:bob?secret=$secret&issuer=Real").issuer)
        assertEquals("Label", valid("otpauth://totp/Label:bob?secret=$secret").issuer)
        assertEquals("Label", valid("otpauth://totp/Label%3Abob?secret=$secret").issuer)
    }

    @Test fun spaceAfterColonInLabelIsTrimmed() {
        assertEquals("bob", valid("otpauth://totp/Example:%20bob?secret=$secret").accountName)
    }

    @Test fun plusMeansSpaceInParametersButNotInLabel() {
        val d = valid("otpauth://totp/a+b?secret=$secret&issuer=Big+Bank")
        assertEquals("Big Bank", d.issuer)
        assertEquals("a+b", d.accountName)
    }

    @Test fun schemeAndTypeAreCaseInsensitive() {
        valid("OTPAUTH://TOTP/x?secret=$secret")
    }

    @Test fun unknownParametersIgnored() {
        valid("otpauth://totp/x?secret=$secret&image=https%3A%2F%2Fexample.com%2Flogo.png&foo=bar")
    }

    @Test fun rejectsOtherFormats() {
        assertEquals(listOf(ProvisioningError.NOT_OTPAUTH), errors("https://example.com/?secret=$secret"))
        assertEquals(listOf(ProvisioningError.NOT_OTPAUTH), errors("hello world"))
        assertEquals(listOf(ProvisioningError.NOT_OTPAUTH), errors(""))
        assertEquals(listOf(ProvisioningError.HOTP_NOT_SUPPORTED), errors("otpauth://hotp/x?secret=$secret&counter=0"))
        assertEquals(listOf(ProvisioningError.MIGRATION_NOT_SUPPORTED), errors("otpauth-migration://offline?data=CjEKCkhlbGxvId6tvu8"))
        assertEquals(listOf(ProvisioningError.MALFORMED), errors("otpauth://steam/x?secret=$secret"))
        assertEquals(listOf(ProvisioningError.MALFORMED), errors("otpauth://totp"))
    }

    @Test fun rejectsMalformedEncoding() {
        assertEquals(listOf(ProvisioningError.MALFORMED), errors("otpauth://totp/x%ZZ?secret=$secret"))
        assertEquals(listOf(ProvisioningError.MALFORMED), errors("otpauth://totp/x%?secret=$secret"))
        assertEquals(listOf(ProvisioningError.MALFORMED), errors("otpauth://totp/x?secret=$secret&issuer=%FF%FE")) // not UTF-8
    }

    /** Two different values for one setting: refuse rather than guess which one the user saw. */
    @Test fun rejectsDuplicateParameters() {
        assertEquals(listOf(ProvisioningError.DUPLICATE_PARAMETER), errors("otpauth://totp/x?secret=$secret&secret=GEZDGNBVGY3TQOJQ")) // gitleaks:allow (Base32 of "1234567890": RFC test value, not a real secret)
        assertEquals(listOf(ProvisioningError.DUPLICATE_PARAMETER), errors("otpauth://totp/x?secret=$secret&digits=6&DIGITS=8"))
    }

    @Test fun rejectsBadSettings() {
        assertEquals(listOf(ProvisioningError.SECRET_MISSING), errors("otpauth://totp/x?issuer=a"))
        assertEquals(listOf(ProvisioningError.ALGORITHM_UNSUPPORTED), errors("otpauth://totp/x?secret=$secret&algorithm=MD5"))
        assertEquals(listOf(ProvisioningError.DIGITS_UNSUPPORTED), errors("otpauth://totp/x?secret=$secret&digits=seven"))
        assertEquals(listOf(ProvisioningError.DIGITS_UNSUPPORTED), errors("otpauth://totp/x?secret=$secret&digits=99999999999"))
        assertEquals(listOf(ProvisioningError.PERIOD_UNSUPPORTED), errors("otpauth://totp/x?secret=$secret&period=-30"))
        assertEquals(listOf(ProvisioningError.NAME_HAS_HIDDEN_CHARACTERS), errors("otpauth://totp/Bank%E2%80%AEevil?secret=$secret"))
    }

    @Test fun rejectsOversizedInput() {
        assertEquals(listOf(ProvisioningError.TOO_LONG), errors("otpauth://totp/x?secret=$secret&issuer=" + "a".repeat(2100)))
    }

    /** Fuzz-style: random junk must never crash the parser, only be rejected. */
    @Test fun randomInputNeverThrows() {
        val rnd = java.util.Random(6238)
        val alphabet = "otpauth:/?&=%+#ABZ27abz019 \u0000\u202E:/"
        repeat(5000) {
            val s = buildString { repeat(rnd.nextInt(80)) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
            val candidate = if (rnd.nextBoolean()) "otpauth://totp/$s" else s
            OtpAuthUriParser.parse(candidate) // must return, never throw
        }
    }
}
