package app.projectvault.android.keystore

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * The biometric key (ARCHITECTURE.md §3.4): an AES-256-GCM key that lives inside Android Keystore
 * hardware and can never be exported. Android only lets us use it right after a successful STRONG
 * (Class 3) biometric scan, once per operation, and destroys it if a new fingerprint is enrolled.
 */
class BiometricKeys(val alias: String = DEFAULT_ALIAS) {

    sealed interface CipherResult {
        /** Pass this cipher to BiometricPrompt as a CryptoObject; use it only after the prompt succeeds. */
        class Ready(val cipher: Cipher) : CipherResult
        /** Enrolment changed or screen lock removed: the key is gone for good. Recover with the password. */
        data object Invalidated : CipherResult
        /** No key (never created, or deleted). */
        data object Missing : CipherResult
    }

    class KeyDescription(
        val authRequired: Boolean,
        val authPerUse: Boolean,
        val invalidatedByEnrollment: Boolean,
        val strongBiometricOnly: Boolean?,
        val inSecureHardware: Boolean,
        val strongBox: Boolean?,
    )

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    /** Replaces any old key. Returns true if StrongBox (the Pixel's Titan M2 chip) holds it, false for the TEE. */
    fun createKey(): Boolean {
        deleteKey()
        return try {
            generate(strongBox = true)
            true
        } catch (_: StrongBoxUnavailableException) {
            generate(strongBox = false)
            false
        }
    }

    private fun generate(strongBox: Boolean) {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true) // the Keystore picks the IV: we can never reuse one
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .setUnlockedDeviceRequired(true)
            .setIsStrongBoxBacked(strongBox)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG) // 0 = every use
                } else {
                    @Suppress("DEPRECATION")
                    setUserAuthenticationValidityDurationSeconds(-1) // Android 10: -1 = every use, biometric only
                }
            }
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply { init(spec) }.generateKey()
    }

    fun cipherForEncryption(): CipherResult = cipher { key -> init(Cipher.ENCRYPT_MODE, key) }

    fun cipherForDecryption(iv: ByteArray): CipherResult = cipher { key -> init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }

    private fun cipher(setUp: Cipher.(SecretKey) -> Unit): CipherResult {
        val key = keyStore.getKey(alias, null) as? SecretKey ?: return CipherResult.Missing
        return try {
            CipherResult.Ready(Cipher.getInstance(TRANSFORMATION).apply { setUp(key) })
        } catch (_: KeyPermanentlyInvalidatedException) {
            CipherResult.Invalidated
        }
    }

    fun hasKey(): Boolean = keyStore.containsAlias(alias)

    fun deleteKey() {
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    /** Reads the key's real settings back from Android (used by tests and the Security centre). */
    fun describeKey(): KeyDescription? {
        val key = keyStore.getKey(alias, null) as? SecretKey ?: return null
        val info = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE).getKeySpec(key, KeyInfo::class.java) as KeyInfo
        val strongOnly = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            info.userAuthenticationType == KeyProperties.AUTH_BIOMETRIC_STRONG
        } else {
            null
        }
        val inHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX || info.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT
        } else {
            @Suppress("DEPRECATION") info.isInsideSecureHardware
        }
        val strongBox = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX else null
        return KeyDescription(
            authRequired = info.isUserAuthenticationRequired,
            authPerUse = info.userAuthenticationValidityDurationSeconds <= 0,
            invalidatedByEnrollment = info.isInvalidatedByBiometricEnrollment,
            strongBiometricOnly = strongOnly,
            inSecureHardware = inHardware,
            strongBox = strongBox,
        )
    }

    companion object {
        const val DEFAULT_ALIAS = "projectvault.biometric.v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
