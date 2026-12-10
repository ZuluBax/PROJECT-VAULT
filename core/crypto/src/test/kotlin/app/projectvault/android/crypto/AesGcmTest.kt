package app.projectvault.android.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(ExperimentalStdlibApi::class)
class AesGcmTest {
    private val key = ByteArray(32) { it.toByte() }

    /** NIST GCM spec test cases 13 and 14 (all-zero 256-bit key and IV), also reproduced with OpenSSL. */
    @Test fun nistKnownAnswers() {
        assertEquals("530f8afbc74536b9a963b4f1c4cb738b", AesGcm.sealWithNonce(ByteArray(32), ByteArray(12), ByteArray(0), ByteArray(0)).toHexString())
        assertEquals("cea7403d4d606b6e074ec5d3baf39d18d0d1c8a799996bf0265b98b5d48ab919", AesGcm.sealWithNonce(ByteArray(32), ByteArray(12), ByteArray(16), ByteArray(0)).toHexString())
    }

    /** With AAD; computed independently with Python cryptography 46.0.7 (OpenSSL). */
    @Test fun knownAnswerWithAad() {
        val ct = AesGcm.sealWithNonce(key, ByteArray(12) { it.toByte() }, "Project Vault test plaintext".toByteArray(), "header-aad".toByteArray())
        assertEquals("1770b971a086b63bdb20e2e7c5c90c08f0a2a7449c1a36124c029df1726a0b747b1c4360e722ef27c0c118af", ct.toHexString())
    }

    @Test fun roundTrip() {
        val s = AesGcm.seal(key, "secret data".toByteArray(), "aad".toByteArray())
        assertEquals(12, s.nonce.size)
        assertEquals("secret data".length + 16, s.ciphertext.size)
        assertArrayEquals("secret data".toByteArray(), AesGcm.open(key, s.nonce, s.ciphertext, "aad".toByteArray()))
    }

    /** Threat model R15: every seal uses a new nonce, so identical inputs never give identical output. */
    @Test fun freshNonceEveryTime() {
        val nonces = HashSet<String>()
        val ciphertexts = HashSet<String>()
        repeat(2_000) {
            val s = AesGcm.seal(key, "same".toByteArray(), "same".toByteArray())
            nonces += s.nonce.toHexString()
            ciphertexts += s.ciphertext.toHexString()
        }
        assertEquals(2_000, nonces.size)
        assertEquals(2_000, ciphertexts.size)
    }

    /** Threat model R4: any change to ciphertext, tag, nonce, AAD or key is detected. */
    @Test fun everySingleBitFlipIsDetected() {
        val aad = "header".toByteArray()
        val s = AesGcm.seal(key, "account data".toByteArray(), aad)
        for (i in s.ciphertext.indices) for (bit in 0 until 8) {
            val bad = s.ciphertext.copyOf().also { it[i] = (it[i].toInt() xor (1 shl bit)).toByte() }
            assertThrows(AuthenticationFailedException::class.java) { AesGcm.open(key, s.nonce, bad, aad) }
        }
        for (i in s.nonce.indices) {
            val bad = s.nonce.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(AuthenticationFailedException::class.java) { AesGcm.open(key, bad, s.ciphertext, aad) }
        }
        assertThrows(AuthenticationFailedException::class.java) { AesGcm.open(key, s.nonce, s.ciphertext, "headeR".toByteArray()) }
        assertThrows(AuthenticationFailedException::class.java) { AesGcm.open(key.copyOf().also { it[0] = 9 }, s.nonce, s.ciphertext, aad) }
        assertThrows(AuthenticationFailedException::class.java) { AesGcm.open(key, s.nonce, s.ciphertext.copyOf(s.ciphertext.size - 1), aad) }
        assertThrows(AuthenticationFailedException::class.java) { AesGcm.open(key, s.nonce, ByteArray(3), aad) }
    }

    @Test fun wrongSizesRefused() {
        assertThrows(IllegalArgumentException::class.java) { AesGcm.seal(ByteArray(16), ByteArray(1), ByteArray(0)) } // AES-128 not allowed
        assertThrows(IllegalArgumentException::class.java) { AesGcm.open(key, ByteArray(8), ByteArray(32), ByteArray(0)) }
    }
}
