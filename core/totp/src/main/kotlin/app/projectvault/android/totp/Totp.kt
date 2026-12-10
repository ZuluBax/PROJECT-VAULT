package app.projectvault.android.totp

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * RFC 6238 time-based one-time passwords, built on RFC 4226 HOTP. Fully offline: the only input
 * is the phone's clock. HMAC comes from the platform (javax.crypto), so no crypto is hand-written.
 */
object Totp {
    private val POWERS_OF_TEN = intArrayOf(1, 10, 100, 1_000, 10_000, 100_000, 1_000_000, 10_000_000, 100_000_000)

    /** Time step number (RFC 6238 "T"). Long, so dates after 2038 work. */
    fun counterAt(epochSeconds: Long, periodSeconds: Int): Long {
        require(epochSeconds >= 0) { "clock is before 1970" }
        require(periodSeconds > 0) { "period must be positive" }
        return epochSeconds / periodSeconds
    }

    /** Whole seconds until the code changes (1..period), for the countdown indicator. */
    fun secondsRemaining(epochSeconds: Long, periodSeconds: Int): Int {
        require(epochSeconds >= 0) { "clock is before 1970" }
        return periodSeconds - (epochSeconds % periodSeconds).toInt()
    }

    fun generate(parameters: TotpParameters, epochSeconds: Long): String {
        val secret = parameters.secretCopy()
        try {
            return hotp(secret, counterAt(epochSeconds, parameters.periodSeconds), parameters.algorithm, parameters.digits)
        } finally {
            secret.fill(0)
        }
    }

    /** RFC 4226 section 5.3: HMAC the 8-byte big-endian counter, then "dynamic truncation". */
    fun hotp(secret: ByteArray, counter: Long, algorithm: OtpAlgorithm, digits: Int): String {
        require(digits in 1 until POWERS_OF_TEN.size) { "unsupported digits" }
        val message = ByteArray(8) { i -> (counter ushr (56 - 8 * i)).toByte() }
        val mac = Mac.getInstance(algorithm.macName)
        mac.init(SecretKeySpec(secret, algorithm.macName))
        val hash = mac.doFinal(message)
        val offset = hash[hash.size - 1].toInt() and 0x0f
        val binary = ((hash[offset].toInt() and 0x7f) shl 24) or
            ((hash[offset + 1].toInt() and 0xff) shl 16) or
            ((hash[offset + 2].toInt() and 0xff) shl 8) or
            (hash[offset + 3].toInt() and 0xff)
        hash.fill(0)
        return (binary % POWERS_OF_TEN[digits]).toString().padStart(digits, '0')
    }
}
