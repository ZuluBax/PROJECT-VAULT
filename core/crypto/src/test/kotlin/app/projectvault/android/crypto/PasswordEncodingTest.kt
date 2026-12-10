package app.projectvault.android.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PasswordEncodingTest {
    @Test fun sameTextTypedDifferentlyGivesSameBytes() {
        val composed = "café pass phrase"   // é as one character
        val decomposed = "café pass phrase" // e + combining accent
        assertArrayEquals(PasswordEncoding.toBytes(composed), PasswordEncoding.toBytes(decomposed))
    }

    @Test fun utf8() {
        assertArrayEquals("päss ✓".toByteArray(Charsets.UTF_8), PasswordEncoding.toBytes("päss ✓"))
    }
}
