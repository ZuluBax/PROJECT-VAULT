package app.projectvault.android.keystore

import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Google's hardware attestation root PUBLIC KEYS (SubjectPublicKeyInfo, Base64). Source: the official list at
 * https://android.googleapis.com/attestation/root, linked from developer.android.com key-attestation docs,
 * downloaded 2026-12-10; both also appear on the docs page. Compared by public key (as Google advises),
 * because older phones carry an earlier certificate for the same RSA key.
 *  - RSA 4096 root, certificate 2022-03-20 to 2042-03-15, SHA-256 CE:DB:1C:B6:DC:89:6A:E5:...
 *  - EC P-384 "Key Attestation CA1", 2025-07-17 to 2035-07-15, SHA-256 6D:9D:B4:CE:6C:5C:0B:29:...
 * Re-check that list when Google announces a root change.
 */
object AttestationRoots {
    private const val GOOGLE_RSA_ROOT = "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAr7bHgiuxpwHsK7Qui8xUFmOr75gvMsd/dTEDDJdSSxtf6An7xyqpRR90PL2abxM1dEqlXnf2tqw1Ne4Xwl5jlRfdnJLmN0pTy/4lj4/7tv0Sk3iiKkypnEUtR6WfMgH0QZfKHM1+di+y9TFRtv6y//0rb+T+W8a9nsNL/ggjnar86461qO0rOs2cXjp3kOG1FEJ5MVmFmBGtnrKpa73XpXyTqRxB/M0n1n/W9nGqC4FSYa04T6N5RIZGBN2z2MT5IKGbFlbC8UrW0DxW7AYImQQcHtGl/m00QLVWutHQoVJYnFPlXTcHYvASLu+RhhsbDmxMgJJ0mcDpvsC4PjvB+TxywElgS70vE0XmLD+OJtvsBslHZvPBKCOdT0MS+tgSOIfga+z1Z1g7+DVagf7quvmag8jfPioyKvxnK/EgsTUVi2ghzq8wm27ud/mIM7AY2qEORR8Go3TVB4HzWQgpZrt3i5MIlCaY504LzSRiigHCzAPlHws+W0rB5N+er5/2pJKnfBSDiCiFAVtCLOZ7gLiMm0jhO2B6tUXHI/+MRPjy02i59lINMRRev56GKtcd9qO/0kUJWdZTdA2XoS82ixPvZtXQpUpuL12ab+9EaDK8Z4RHJYYfCT3Q5vNAXaiWQ+8PTWm2QgBR/bkwSWc+NpUFgNPN9PvQi8WEg5UmAGMCAwEAAQ=="
    private const val GOOGLE_EC_ROOT = "MHYwEAYHKoZIzj0CAQYFK4EEACIDYgAEI9ojcU7fPlsFCjxy6IRqzgeOoK0b+YsV9FPQywiyw8EQRTkJ9u3qwfnI4DGoSLlBqClTXJfgfCcZvs60FikNMHnu4fkRzObfgDkU2KNXezT9/RQ+XvNslxPHrHCowhGr"

    val google: List<PublicKey> by lazy {
        listOf(GOOGLE_RSA_ROOT to "RSA", GOOGLE_EC_ROOT to "EC").map { (b64, alg) ->
            KeyFactory.getInstance(alg).generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(b64)))
        }
    }
}
