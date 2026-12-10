package app.projectvault.android.crypto

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.bouncycastle.crypto.generators.SCrypt

/**
 * Password-to-key functions used ONLY to read other apps' exports (Aegis: scrypt; 2FAS: PBKDF2-HMAC-SHA256).
 * Project Vault itself always uses Argon2id. Settings come from untrusted files, so they're capped before
 * running (threat model R5): scrypt at most 256 MiB of memory, PBKDF2 at most 10 million rounds.
 */
object ImportKdf {
    private const val MAX_SCRYPT_MEMORY = 256L * 1024 * 1024
    private val PBKDF2_ITERATIONS = 1..10_000_000

    fun scrypt(password: ByteArray, salt: ByteArray, n: Int, r: Int, p: Int, length: Int): ByteArray {
        val powerOfTwo = n > 1 && (n and (n - 1)) == 0
        val memory = 128L * n * r
        if (!powerOfTwo || r !in 1..32 || p !in 1..16 || memory > MAX_SCRYPT_MEMORY || length !in 16..64) {
            throw KdfParametersRejectedException()
        }
        return try {
            SCrypt.generate(password, salt, n, r, p, length)
        } catch (_: OutOfMemoryError) {
            throw KdfOutOfMemoryException()
        }
    }

    fun pbkdf2Sha256(password: CharArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        if (iterations !in PBKDF2_ITERATIONS || length !in 16..64) throw KdfParametersRejectedException()
        val spec = PBEKeySpec(password, salt, iterations, length * 8)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
