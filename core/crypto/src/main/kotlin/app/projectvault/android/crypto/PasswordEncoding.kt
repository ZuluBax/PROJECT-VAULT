package app.projectvault.android.crypto

/**
 * Turns a typed password into bytes for Argon2id. Unicode NFC normalisation first, so the same
 * password typed on different keyboards (e.g. "é" as one character or as "e" + accent) always
 * gives the same key. The caller must wipe the returned array.
 */
object PasswordEncoding {
    fun toBytes(password: CharSequence): ByteArray =
        java.text.Normalizer.normalize(password, java.text.Normalizer.Form.NFC).toByteArray(Charsets.UTF_8)
}
