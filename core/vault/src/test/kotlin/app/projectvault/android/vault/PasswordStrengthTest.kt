package app.projectvault.android.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordStrengthTest {
    private fun eval(p: String) = PasswordStrength.evaluate(p)

    @Test fun commonPasswordsAreBlocked() {
        for (p in listOf("password", "123456789012", "qwertyuiop12", "iloveyou1234", "Password1", "letmein12345")) {
            val a = eval(p)
            // Some of these are < 12 chars; all should be blocked for being weak or common.
            assertTrue("'$p' should be blocked", a.blocked)
        }
    }

    @Test fun leetspeakOfACommonPasswordIsBlocked() {
        // p@ssw0rd normalises to password (a common password) even though the literal isn't in the list.
        assertTrue(eval("p@ssw0rd1234").blocked || eval("p@ssw0rd1234").reasons.any { it.contains("common", true) })
    }

    @Test fun trivialPatternsAreBlocked() {
        for (p in listOf("aaaaaaaaaaaa", "123456123456", "abcdefghijkl", "111111111111")) {
            assertTrue("'$p' should be blocked", eval(p).blocked)
        }
    }

    @Test fun tooShortIsBlocked() {
        assertTrue(eval("Short1!").blocked)
        assertTrue(eval("").blocked)
    }

    @Test fun aRandomStrongPasswordIsAllowed() {
        val a = eval("7xQ!vmust-Rhino_42kL")
        assertFalse("reasons: ${a.reasons}", a.blocked)
        assertTrue(a.strength >= PasswordStrength.Strength.GOOD)
    }

    @Test fun aThreeWordPassphraseIsAllowedAndRatedWell() {
        val a = eval("correct horse battery staple")
        assertFalse(a.blocked)
        assertTrue(a.strength >= PasswordStrength.Strength.GOOD)
    }

    @Test fun strengthRisesWithLengthAndVariety() {
        assertTrue(eval("aaaaaaaaaaaaa").strength < eval("River9-Lantern-Dust").strength)
        assertEquals(PasswordStrength.Strength.VERY_WEAK, eval("aaaaaaaaaaaa").strength)
    }

    @Test fun meterNeverThrowsOnOddInput() {
        for (p in listOf("   ", "😀😀😀😀😀😀😀😀😀😀😀😀", "\u0000\u0000\u0000\u0000\u0000\u0000", "a".repeat(5000))) {
            PasswordStrength.evaluate(p) // must return, not throw
        }
    }
}
