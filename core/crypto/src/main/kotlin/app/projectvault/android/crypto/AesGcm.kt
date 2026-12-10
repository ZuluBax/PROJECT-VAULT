package app.projectvault.android.crypto

import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Thrown when GCM's authentication tag doesn't match: wrong key, or data was changed. */
class AuthenticationFailedException : Exception("authentication failed")

/** An AES-GCM result: the nonce it was made with, and the ciphertext with the 16-byte tag appended. */
class Sealed(val nonce: ByteArray, val ciphertext: ByteArray)

/**
 * AES-256-GCM from the platform (javax.crypto). Every call to [seal] draws a fresh random 96-bit
 * nonce, so a nonce is never reused with the same key (threat model R15).
 */
object AesGcm {
    const val KEY_LENGTH = 32
    const val NONCE_LENGTH = 12
    const val TAG_LENGTH = 16

    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray): Sealed {
        val nonce = CryptoRandom.bytes(NONCE_LENGTH)
        return Sealed(nonce, sealWithNonce(key, nonce, plaintext, aad))
    }

    fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == KEY_LENGTH) { "AES-256 key required" }
        require(nonce.size == NONCE_LENGTH) { "96-bit nonce required" }
        if (ciphertext.size < TAG_LENGTH) throw AuthenticationFailedException()
        val cipher = cipher(Cipher.DECRYPT_MODE, key, nonce)
        cipher.updateAAD(aad)
        return try {
            cipher.doFinal(ciphertext)
        } catch (_: AEADBadTagException) {
            throw AuthenticationFailedException()
        }
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_LENGTH * 8, nonce))
        }

    /** Known-answer tests only. Production code must use [seal], which picks the nonce. */
    internal fun sealWithNonce(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == KEY_LENGTH) { "AES-256 key required" }
        require(nonce.size == NONCE_LENGTH) { "96-bit nonce required" }
        val cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce)
        cipher.updateAAD(aad)
        return cipher.doFinal(plaintext)
    }
}
