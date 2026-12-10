package app.projectvault.android.keystore

import app.projectvault.android.keystore.IntegrityVerdict.Reason
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import org.bouncycastle.asn1.ASN1Encodable
import org.bouncycastle.asn1.ASN1Enumerated
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.ASN1ObjectIdentifier
import org.bouncycastle.asn1.ASN1Boolean
import org.bouncycastle.asn1.DEROctetString
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.DERTaggedObject
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Builds fake attestation chains (test root → intermediate → leaf with a KeyDescription extension)
 * shaped like Android's (attestation schema: developer.android.com key-attestation "Attestation extension data schema").
 */
class AttestationVerifierTest {
    private fun ecKeys(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val root = ecKeys()
    private val intermediate = ecKeys()
    private val leafKey = ecKeys()
    private val challenge = ByteArray(32) { it.toByte() }

    private fun cert(subject: String, subjectKey: KeyPair, issuer: String, issuerKey: KeyPair, extension: ASN1Encodable? = null): X509Certificate {
        val b = JcaX509v3CertificateBuilder(X500Name("CN=$issuer"), BigInteger.ONE, Date(0), Date(4_102_444_800_000), X500Name("CN=$subject"), subjectKey.public)
        if (extension != null) b.addExtension(ASN1ObjectIdentifier(AttestationVerifier.KEY_DESCRIPTION_OID), false, extension)
        return JcaX509CertificateConverter().getCertificate(b.build(JcaContentSignerBuilder("SHA256withECDSA").build(issuerKey.private)))
    }

    /** KeyDescription with a RootOfTrust ([704]) in the hardware-enforced list. */
    private fun keyDescription(
        securityLevel: Int = 1, locked: Boolean = true, bootState: Int = 0,
        challenge: ByteArray = this.challenge, rootOfTrust: Boolean = true,
    ): ASN1Encodable {
        val hw = if (rootOfTrust) {
            DERSequence(DERTaggedObject(true, 704, DERSequence(arrayOf<ASN1Encodable>(
                DEROctetString(ByteArray(32) { 7 }), ASN1Boolean.getInstance(locked), ASN1Enumerated(bootState), DEROctetString(ByteArray(32) { 9 }),
            ))))
        } else {
            DERSequence()
        }
        return DERSequence(arrayOf<ASN1Encodable>(
            ASN1Integer(200), ASN1Enumerated(securityLevel), ASN1Integer(200), ASN1Enumerated(securityLevel),
            DEROctetString(challenge), DEROctetString(ByteArray(0)), DERSequence(), hw,
        ))
    }

    private fun chain(description: ASN1Encodable? = keyDescription(), leafSigner: KeyPair = intermediate): List<X509Certificate> = listOf(
        cert("leaf", leafKey, "intermediate", leafSigner, description),
        cert("intermediate", intermediate, "root", root),
        cert("root", root, "root", root),
    )

    private fun verify(c: List<X509Certificate>, ch: ByteArray = challenge) = AttestationVerifier.verify(c, ch, listOf(root.public))

    @Test fun lockedVerifiedPhoneIsTrusted() {
        assertEquals(IntegrityVerdict.Trusted(selfSignedSystem = false, strongBox = false), verify(chain()))
        assertEquals(IntegrityVerdict.Trusted(selfSignedSystem = false, strongBox = true), verify(chain(keyDescription(securityLevel = 2))))
    }

    /** A re-locked bootloader with the owner's own signing key (e.g. GrapheneOS) isn't rooted. */
    @Test fun relockedCustomSystemIsTrusted() {
        assertEquals(IntegrityVerdict.Trusted(selfSignedSystem = true, strongBox = false), verify(chain(keyDescription(bootState = 1))))
    }

    @Test fun unlockedBootloaderIsBlocked() {
        assertEquals(IntegrityVerdict.Untrusted(Reason.BOOTLOADER_UNLOCKED), verify(chain(keyDescription(locked = false, bootState = 2))))
        assertEquals(IntegrityVerdict.Untrusted(Reason.BOOTLOADER_UNLOCKED), verify(chain(keyDescription(locked = false, bootState = 0))))
    }

    @Test fun unverifiedOrFailedSystemIsBlocked() {
        assertEquals(IntegrityVerdict.Untrusted(Reason.SYSTEM_NOT_VERIFIED), verify(chain(keyDescription(bootState = 2))))
        assertEquals(IntegrityVerdict.Untrusted(Reason.SYSTEM_NOT_VERIFIED), verify(chain(keyDescription(bootState = 3))))
    }

    @Test fun softwareOnlyProofIsBlocked() {
        assertEquals(IntegrityVerdict.Untrusted(Reason.SOFTWARE_ONLY), verify(chain(keyDescription(securityLevel = 0))))
    }

    @Test fun wrongChallengeIsBlocked() {
        assertEquals(IntegrityVerdict.Untrusted(Reason.CHALLENGE_MISMATCH), verify(chain(), ByteArray(32) { 1 }))
    }

    @Test fun unknownRootIsBlocked() {
        assertEquals(IntegrityVerdict.Untrusted(Reason.UNKNOWN_ROOT), AttestationVerifier.verify(chain(), challenge, listOf(ecKeys().public)))
    }

    /** A leaf signed by a key other than the intermediate's: forged proof. */
    @Test fun brokenSignatureIsBlocked() {
        assertEquals(IntegrityVerdict.Untrusted(Reason.BAD_CHAIN), verify(chain(leafSigner = ecKeys())))
    }

    @Test fun missingOrGarbageDataIsBlocked() {
        assertEquals(IntegrityVerdict.Untrusted(Reason.MALFORMED), verify(chain(description = null)))
        assertEquals(IntegrityVerdict.Untrusted(Reason.MALFORMED), verify(chain(keyDescription(rootOfTrust = false))))
        assertEquals(IntegrityVerdict.Untrusted(Reason.MALFORMED), verify(chain(DEROctetString(byteArrayOf(1, 2, 3)))))
        assertEquals(IntegrityVerdict.Untrusted(Reason.MALFORMED), verify(emptyList()))
    }

    @Test fun googleRootsLoad() {
        val keys = AttestationRoots.google
        assertEquals(listOf("RSA", "EC"), keys.map { it.algorithm })
        assertTrue(keys.all { it.encoded.size > 90 })
    }
}
