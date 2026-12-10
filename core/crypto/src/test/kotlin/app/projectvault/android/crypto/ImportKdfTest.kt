package app.projectvault.android.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(ExperimentalStdlibApi::class)
class ImportKdfTest {
    /** RFC 7914 section 12, also reproduced with Python hashlib.scrypt. */
    @Test fun scryptRfcVector() {
        assertEquals(
            "fdbabe1c9d3472007856e7190d01e9fe7c6ad7cbc8237830e77376634b3731622eaf30d92e22a3886ff109279d9830dac727afb94a83ee6d8360cbdfa2cc0640",
            ImportKdf.scrypt("password".toByteArray(), "NaCl".toByteArray(), 1024, 8, 16, 64).toHexString(),
        )
    }

    /** RFC 7914 section 11 (PBKDF2-HMAC-SHA256) and a 2FAS-style 10,000-round case, both from Python hashlib. */
    @Test fun pbkdf2Vectors() {
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            ImportKdf.pbkdf2Sha256("passwd".toCharArray(), "salt".toByteArray(), 1, 64).toHexString(),
        )
        assertEquals(
            "f6c75a7e9483e60fd3857cdaa6d79f5f0f9f4c629277068d00c9c7022adda5eb",
            ImportKdf.pbkdf2Sha256("import test password".toCharArray(), "0123456789abcdef0123456789abcdef".toByteArray(), 10_000, 32).toHexString(),
        )
    }

    /** A crafted export must not make the phone allocate gigabytes or spin for minutes. */
    @Test fun absurdSettingsRefused() {
        val salt = ByteArray(16)
        assertThrows(KdfParametersRejectedException::class.java) { ImportKdf.scrypt(ByteArray(1), salt, 1 shl 22, 8, 1, 32) }
        assertThrows(KdfParametersRejectedException::class.java) { ImportKdf.scrypt(ByteArray(1), salt, 1000, 8, 1, 32) } // not a power of 2
        assertThrows(KdfParametersRejectedException::class.java) { ImportKdf.scrypt(ByteArray(1), salt, 1 shl 15, 64, 1, 32) }
        assertThrows(KdfParametersRejectedException::class.java) { ImportKdf.scrypt(ByteArray(1), salt, 1 shl 15, 8, 64, 32) }
        assertThrows(KdfParametersRejectedException::class.java) { ImportKdf.pbkdf2Sha256(CharArray(1), salt, 50_000_000, 32) }
        assertThrows(KdfParametersRejectedException::class.java) { ImportKdf.pbkdf2Sha256(CharArray(1), salt, 0, 32) }
    }
}
