package app.projectvault.android.totp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Base32Test {
    /** RFC 4648 section 10 test vectors. */
    @Test fun rfc4648Vectors() {
        mapOf(
            "" to "", "MY======" to "f", "MZXQ====" to "fo", "MZXW6===" to "foo",
            "MZXW6YQ=" to "foob", "MZXW6YTB" to "fooba", "MZXW6YTBOI======" to "foobar",
        ).forEach { (encoded, plain) -> assertArrayEquals(encoded, plain.toByteArray(), Base32.decode(encoded)) }
    }

    @Test fun paddingIsOptional() {
        assertArrayEquals("foobar".toByteArray(), Base32.decode("MZXW6YTBOI"))
        assertArrayEquals("f".toByteArray(), Base32.decode("MY"))
    }

    @Test fun invalidCharactersRejected() {
        for (bad in listOf("MZXW6YT1", "MZXW6YT0", "MZXW6YT8", "MZXW 6YT", "mzxw6ytb", "MZX!6YTB")) {
            assertThrows(bad, Base32Exception::class.java) { Base32.decode(bad) }
        }
    }

    /** Lengths 1, 3 and 6 (mod 8) can't come from any byte string. */
    @Test fun impossibleLengthsRejected() {
        for (bad in listOf("M", "MZX", "MZXW6Y", "MZXW6YTBO")) {
            assertThrows(bad, Base32Exception::class.java) { Base32.decode(bad) }
        }
    }

    @Test fun misplacedPaddingRejected() {
        for (bad in listOf("MY=Y====", "=MY======", "MY=====", "MZXW6YTB========")) {
            assertThrows(bad, Base32Exception::class.java) { Base32.decode(bad) }
        }
    }
}
