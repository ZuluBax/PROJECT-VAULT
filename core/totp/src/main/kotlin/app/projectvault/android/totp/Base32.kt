package app.projectvault.android.totp

class Base32Exception(message: String) : IllegalArgumentException(message)

/**
 * RFC 4648 Base32 decoding (the format 2FA secret keys are shared in). Strict about characters
 * and padding. Callers normalise user typing first (see [ProvisioningValidator]).
 *
 * Leftover bits in the last character are ignored, not rejected: some services generate secrets
 * as random Base32 strings whose length doesn't fall on a byte boundary, and other authenticators
 * accept them.
 */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    /** Unpadded length mod 8 -> valid? (1, 3 and 6 leftover characters can't encode whole bytes.) */
    private val VALID_REMAINDERS = setOf(0, 2, 4, 5, 7)

    fun decode(input: String): ByteArray {
        val firstPad = input.indexOf('=')
        val body = if (firstPad < 0) input else input.substring(0, firstPad)
        if (firstPad >= 0) {
            val padding = input.substring(firstPad)
            if (padding.any { it != '=' }) throw Base32Exception("padding in the middle")
            if (input.length % 8 != 0 || padding.length >= 8 || body.isEmpty()) throw Base32Exception("bad padding")
            if ((body.length + padding.length) % 8 != 0) throw Base32Exception("bad padding")
        }
        if (body.length % 8 !in VALID_REMAINDERS) throw Base32Exception("impossible length")
        if (firstPad >= 0 && body.length % 8 == 0) throw Base32Exception("unneeded padding")

        val out = ByteArray(body.length * 5 / 8)
        var buffer = 0
        var bits = 0
        var index = 0
        for (c in body) {
            val value = ALPHABET.indexOf(c)
            if (value < 0) throw Base32Exception("invalid character")
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out[index++] = (buffer shr bits).toByte()
                buffer = buffer and ((1 shl bits) - 1)
            }
        }
        return out
    }
}
