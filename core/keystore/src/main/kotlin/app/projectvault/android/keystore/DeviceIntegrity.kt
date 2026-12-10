package app.projectvault.android.keystore

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

/**
 * Asks the phone's security chip to vouch for its boot state (key attestation), fully offline.
 * Creates a throwaway signing key bound to a fresh random challenge (so an old proof can't be replayed),
 * reads the chip-signed certificate chain, checks it with [AttestationVerifier], and deletes the key.
 *
 * Honest limit (spec §8): this detects an unlocked bootloader or modified system, which nearly all
 * rooting needs. It cannot stop malware that already has root from tampering with the app itself.
 */
class DeviceIntegrity(private val alias: String = "projectvault.attestation") {

    fun check(): IntegrityVerdict {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return try {
            if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAttestationChallenge(challenge)
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE).apply { initialize(spec) }.generateKeyPair()
            val chain = keyStore.getCertificateChain(alias)?.map { it as X509Certificate }
                ?: return IntegrityVerdict.Untrusted(IntegrityVerdict.Reason.MALFORMED)
            AttestationVerifier.verify(chain, challenge, AttestationRoots.google)
        } catch (_: ProviderException) {
            IntegrityVerdict.Untrusted(IntegrityVerdict.Reason.SOFTWARE_ONLY) // attestation not supported here
        } catch (_: Exception) {
            IntegrityVerdict.Untrusted(IntegrityVerdict.Reason.MALFORMED)
        } finally {
            // Best effort: the throwaway key holds nothing secret, and a leftover is replaced on the next check.
            try {
                keyStore.deleteEntry(alias)
            } catch (_: Exception) {
            }
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
