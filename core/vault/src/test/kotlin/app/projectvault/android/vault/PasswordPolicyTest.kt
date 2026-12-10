package app.projectvault.android.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PasswordPolicyTest {
    @Test fun lengthRules() {
        PasswordPolicy.check("a".repeat(12))
        PasswordPolicy.check("a".repeat(4096))
        assertEquals(PasswordPolicyException.Reason.TOO_SHORT, assertThrows(PasswordPolicyException::class.java) { PasswordPolicy.check("a".repeat(11)) }.reason)
        assertEquals(PasswordPolicyException.Reason.TOO_LONG, assertThrows(PasswordPolicyException::class.java) { PasswordPolicy.check("a".repeat(4097)) }.reason)
    }

    /** 11 emoji are 22 UTF-16 units but only 11 characters: still too short. */
    @Test fun countsCharactersNotCodeUnits() {
        assertThrows(PasswordPolicyException::class.java) { PasswordPolicy.check("🔐".repeat(11)) }
        PasswordPolicy.check("🔐".repeat(12))
    }
}
