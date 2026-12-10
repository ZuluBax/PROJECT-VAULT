package app.projectvault.android.totp

/** HMAC algorithms allowed by spec §2.2. [macName] is the platform (JCA) name, [uriName] the otpauth:// spelling. */
enum class OtpAlgorithm(val macName: String, val uriName: String) {
    SHA1("HmacSHA1", "SHA1"),
    SHA256("HmacSHA256", "SHA256"),
    SHA512("HmacSHA512", "SHA512"),
}
