package app.projectvault.android.crypto

import java.security.SecureRandom

/** The one source of randomness for keys, salts and nonces. */
object CryptoRandom {
    private val random = SecureRandom()
    fun bytes(count: Int): ByteArray = ByteArray(count).also { random.nextBytes(it) }
}
