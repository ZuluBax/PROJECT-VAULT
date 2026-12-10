package app.projectvault.android.keystore

import java.security.MessageDigest
import java.security.PublicKey
import java.security.cert.X509Certificate
import org.bouncycastle.asn1.ASN1Boolean
import org.bouncycastle.asn1.ASN1Enumerated
import org.bouncycastle.asn1.ASN1OctetString
import org.bouncycastle.asn1.ASN1Primitive
import org.bouncycastle.asn1.ASN1Sequence
import org.bouncycastle.asn1.ASN1TaggedObject

/** The device check's result. Only [Trusted] lets the release app open. */
sealed interface IntegrityVerdict {
    data class Trusted(val selfSignedSystem: Boolean, val strongBox: Boolean) : IntegrityVerdict
    data class Untrusted(val reason: Reason) : IntegrityVerdict

    enum class Reason {
        BOOTLOADER_UNLOCKED,      // the usual sign of a rooted (or rootable) phone
        SYSTEM_NOT_VERIFIED,      // modified or unverified system software
        SOFTWARE_ONLY,            // no hardware proof available (emulators, some very old phones)
        UNKNOWN_ROOT,             // the proof isn't signed by Google's attestation roots
        BAD_CHAIN,                // a signature in the proof doesn't check out (forged)
        CHALLENGE_MISMATCH,       // a replayed or substituted proof
        MALFORMED,                // the proof couldn't be read
    }
}

/**
 * Reads and checks an Android key-attestation certificate chain (developer.android.com, "Verify hardware-backed
 * key pairs with key attestation"). Never throws: any problem becomes a verdict, and every unclear case is
 * Untrusted. Offline by design, so certificate revocation (an online list) is not checked: documented limit.
 */
object AttestationVerifier {
    const val KEY_DESCRIPTION_OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val ROOT_OF_TRUST_TAG = 704
    private const val SECURITY_LEVEL_SOFTWARE = 0
    private const val SECURITY_LEVEL_STRONGBOX = 2
    private const val BOOT_VERIFIED = 0
    private const val BOOT_SELF_SIGNED = 1

    fun verify(chain: List<X509Certificate>, challenge: ByteArray, trustedRoots: List<PublicKey>): IntegrityVerdict {
        if (chain.isEmpty()) return untrusted(IntegrityVerdict.Reason.MALFORMED)

        // 1. Every certificate is signed by the next one, and the last one is self-signed.
        for (i in chain.indices) {
            val signer = if (i + 1 < chain.size) chain[i + 1] else chain[i]
            if (runCatching { chain[i].verify(signer.publicKey) }.isFailure) return untrusted(IntegrityVerdict.Reason.BAD_CHAIN)
        }
        // 2. The root is one of Google's attestation roots (compared by public key).
        val rootKey = chain.last().publicKey.encoded
        if (trustedRoots.none { MessageDigest.isEqual(it.encoded, rootKey) }) return untrusted(IntegrityVerdict.Reason.UNKNOWN_ROOT)

        // 3. Read the attestation data from the leaf.
        val description = try {
            val raw = chain.first().getExtensionValue(KEY_DESCRIPTION_OID) ?: return untrusted(IntegrityVerdict.Reason.MALFORMED)
            ASN1Sequence.getInstance(ASN1Primitive.fromByteArray(ASN1OctetString.getInstance(raw).octets))
        } catch (_: Exception) {
            return untrusted(IntegrityVerdict.Reason.MALFORMED)
        }
        return try {
            judge(description, challenge)
        } catch (_: Exception) {
            untrusted(IntegrityVerdict.Reason.MALFORMED)
        }
    }

    /**
     * KeyDescription ::= SEQUENCE { attestationVersion, attestationSecurityLevel, keyMintVersion,
     *   keyMintSecurityLevel, attestationChallenge, uniqueId, softwareEnforced, hardwareEnforced }
     * RootOfTrust ::= SEQUENCE { verifiedBootKey, deviceLocked BOOLEAN, verifiedBootState ENUMERATED, ... }
     */
    private fun judge(d: ASN1Sequence, challenge: ByteArray): IntegrityVerdict {
        val securityLevel = ASN1Enumerated.getInstance(d.getObjectAt(1)).value.toInt()
        if (securityLevel == SECURITY_LEVEL_SOFTWARE) return untrusted(IntegrityVerdict.Reason.SOFTWARE_ONLY)
        val attestedChallenge = ASN1OctetString.getInstance(d.getObjectAt(4)).octets
        if (!MessageDigest.isEqual(attestedChallenge, challenge)) return untrusted(IntegrityVerdict.Reason.CHALLENGE_MISMATCH)

        // RootOfTrust must come from the HARDWARE-enforced list: a software claim proves nothing.
        val hardware = ASN1Sequence.getInstance(d.getObjectAt(7))
        val rootOfTrust = hardware.firstOrNull { it is ASN1TaggedObject && it.tagNo == ROOT_OF_TRUST_TAG }
            ?.let { ASN1Sequence.getInstance((it as ASN1TaggedObject).explicitBaseObject) }
            ?: return untrusted(IntegrityVerdict.Reason.MALFORMED)
        val locked = ASN1Boolean.getInstance(rootOfTrust.getObjectAt(1)).isTrue
        val bootState = ASN1Enumerated.getInstance(rootOfTrust.getObjectAt(2)).value.toInt()

        if (!locked) return untrusted(IntegrityVerdict.Reason.BOOTLOADER_UNLOCKED)
        if (bootState != BOOT_VERIFIED && bootState != BOOT_SELF_SIGNED) return untrusted(IntegrityVerdict.Reason.SYSTEM_NOT_VERIFIED)
        return IntegrityVerdict.Trusted(selfSignedSystem = bootState == BOOT_SELF_SIGNED, strongBox = securityLevel == SECURITY_LEVEL_STRONGBOX)
    }

    private fun untrusted(reason: IntegrityVerdict.Reason) = IntegrityVerdict.Untrusted(reason)
}
