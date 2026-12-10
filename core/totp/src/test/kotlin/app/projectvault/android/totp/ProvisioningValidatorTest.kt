package app.projectvault.android.totp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvisioningValidatorTest {
    private val goodSecret = "JBSWY3DPEHPK3PXP" // 10 bytes

    private fun valid(r: ProvisioningResult): ProvisioningData {
        assertTrue("expected valid but was $r", r is ProvisioningResult.Valid)
        return (r as ProvisioningResult.Valid).data
    }

    private fun errors(r: ProvisioningResult): List<ProvisioningError> {
        assertTrue("expected invalid but was $r", r is ProvisioningResult.Invalid)
        return (r as ProvisioningResult.Invalid).errors
    }

    @Test fun acceptsTypicalManualEntry() {
        val d = valid(ProvisioningValidator.validate("Example Co", "alice@example.com", goodSecret))
        assertEquals("Example Co", d.issuer)
        assertEquals("alice@example.com", d.accountName)
        assertEquals(TotpParameters(Base32.decode(goodSecret)), d.parameters)
    }

    /** People copy secrets in groups, in lower case, with padding. All should work. */
    @Test fun normalisesHowPeopleTypeSecrets() {
        val expected = Base32.decode(goodSecret)
        for (typed in listOf("jbsw y3dp ehpk 3pxp", "JBSW-Y3DP-EHPK-3PXP", " JBSWY3DPEHPK3PXP ", "JBSWY3DPEHPK3PXP======")) {
            assertEquals(typed, TotpParameters(expected), valid(ProvisioningValidator.validate("X", "", typed)).parameters)
        }
    }

    @Test fun trimsNames() {
        val d = valid(ProvisioningValidator.validate("  Example  ", "  bob  ", goodSecret))
        assertEquals("Example", d.issuer)
        assertEquals("bob", d.accountName)
    }

    @Test fun rejectsBadSecrets() {
        assertEquals(listOf(ProvisioningError.SECRET_MISSING), errors(ProvisioningValidator.validate("X", "y", "   ")))
        assertEquals(listOf(ProvisioningError.SECRET_INVALID_CHARACTERS), errors(ProvisioningValidator.validate("X", "y", "JBSWY3DPEHPK3PX1")))
        assertEquals(listOf(ProvisioningError.SECRET_INVALID_CHARACTERS), errors(ProvisioningValidator.validate("X", "y", "JBSWY3DPEHPK3PX!")))
        // 9 characters (9 mod 8 = 1) can't be whole bytes: almost always a cut-off paste.
        assertEquals(listOf(ProvisioningError.SECRET_INCOMPLETE), errors(ProvisioningValidator.validate("X", "y", "JBSWY3DPE")))
        // 15 characters decode to 9 bytes: one short of the 10-byte minimum.
        assertEquals(listOf(ProvisioningError.SECRET_TOO_SHORT), errors(ProvisioningValidator.validate("X", "y", "JBSWY3DPEHPK3PX")))
        assertEquals(listOf(ProvisioningError.SECRET_TOO_SHORT), errors(ProvisioningValidator.validate("X", "y", "JBSWY3D")))
        assertEquals(listOf(ProvisioningError.SECRET_TOO_LONG), errors(ProvisioningValidator.validate("X", "y", "A".repeat(208))))
    }

    @Test fun requiresAtLeastOneName() {
        assertEquals(listOf(ProvisioningError.NAME_MISSING), errors(ProvisioningValidator.validate(" ", "", goodSecret)))
        valid(ProvisioningValidator.validate("", "bob", goodSecret))
    }

    @Test fun nameLengthLimits() {
        valid(ProvisioningValidator.validate("a".repeat(128), "b".repeat(256), goodSecret))
        assertEquals(listOf(ProvisioningError.ISSUER_TOO_LONG), errors(ProvisioningValidator.validate("a".repeat(129), "b", goodSecret)))
        assertEquals(listOf(ProvisioningError.ACCOUNT_TOO_LONG), errors(ProvisioningValidator.validate("a", "b".repeat(257), goodSecret)))
    }

    /** Control and right-to-left override characters can disguise one service as another in the list. */
    @Test fun rejectsHiddenCharactersInNames() {
        for (bad in listOf("Bank\u202Eevil", "Bank\u0000", "Bank\n2", "Bank\u200F", "Bank\u2066x", "Bank\u0085")) {
            assertEquals(bad, listOf(ProvisioningError.NAME_HAS_HIDDEN_CHARACTERS), errors(ProvisioningValidator.validate(bad, "a", goodSecret)))
            assertEquals(bad, listOf(ProvisioningError.NAME_HAS_HIDDEN_CHARACTERS), errors(ProvisioningValidator.validate("a", bad, goodSecret)))
        }
        valid(ProvisioningValidator.validate("Café Zürich 銀行", "名前", goodSecret)) // ordinary non-English text is fine
    }

    @Test fun rejectsUnsupportedSettings() {
        assertEquals(listOf(ProvisioningError.DIGITS_UNSUPPORTED), errors(ProvisioningValidator.validate("X", "y", goodSecret, digits = 7)))
        assertEquals(listOf(ProvisioningError.PERIOD_UNSUPPORTED), errors(ProvisioningValidator.validate("X", "y", goodSecret, periodSeconds = 5)))
        assertEquals(listOf(ProvisioningError.PERIOD_UNSUPPORTED), errors(ProvisioningValidator.validate("X", "y", goodSecret, periodSeconds = 301)))
    }

    @Test fun reportsAllProblemsAtOnce() {
        val e = errors(ProvisioningValidator.validate("", "", "", digits = 5, periodSeconds = 0))
        assertEquals(
            setOf(ProvisioningError.NAME_MISSING, ProvisioningError.SECRET_MISSING, ProvisioningError.DIGITS_UNSUPPORTED, ProvisioningError.PERIOD_UNSUPPORTED),
            e.toSet(),
        )
    }

    /** Error messages are shown on screen: they must never echo the secret back. */
    @Test fun errorMessagesNeverContainInput() {
        ProvisioningError.entries.forEach { assertTrue(!it.userMessage.contains("JBSW")) }
    }
}
