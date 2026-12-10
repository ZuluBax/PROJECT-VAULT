package app.projectvault.android.vault

import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.Totp
import app.projectvault.android.totp.TotpParameters
import app.projectvault.android.vault.importing.ImportBatch
import app.projectvault.android.vault.importing.ImportFailure
import app.projectvault.android.vault.importing.ImportFailure.Kind
import app.projectvault.android.vault.importing.ImportFormat
import app.projectvault.android.vault.importing.ImportResult
import app.projectvault.android.vault.importing.Importer
import app.projectvault.android.vault.importing.SkipReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fixtures are made by scripts/make_import_fixtures.py (independent Python implementation, fake secrets). */
class ImporterTest {
    private val password = "import test password"
    private val s = Base32.decode("JBSWY3DPEHPK3PXP")
    private val s2 = Base32.decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")

    private fun bytes(name: String) = javaClass.getResourceAsStream("/import/$name")!!.readBytes()
    private fun text(name: String) = String(bytes(name), Charsets.UTF_8).trim()
    private fun names(r: ImportResult) = r.accounts.map { "${it.issuer}|${it.accountName}" }

    private fun expectFull(r: ImportResult, format: ImportFormat) {
        assertEquals(format, r.format)
        assertEquals(ProvisioningData("Example Bank", "alice@example.com", TotpParameters(s)), r.accounts[0])
        // Google's export has no period field, so it's always the standard 30 s there.
        val period = if (format == ImportFormat.GOOGLE_AUTHENTICATOR) 30 else 60
        assertEquals(ProvisioningData("Café 銀行", "bob", TotpParameters(s2, OtpAlgorithm.SHA256, 8, period)), r.accounts[1])
        // The imported key really makes the RFC-checked code (see TotpTest independentReferenceVectors).
        assertEquals("324550", Totp.generate(r.accounts[0].parameters, 1_700_000_000))
    }

    @Test fun aegisPlain() {
        val r = Importer.readFile(bytes("aegis_plain.json"), null)
        expectFull(r, ImportFormat.AEGIS)
        assertEquals(listOf("Example Bank|alice@example.com", "Café 銀行|bob", "Third Co|carol"), names(r))
        assertEquals(TotpParameters(s, OtpAlgorithm.SHA512, 6, 30), r.accounts[2].parameters)
        assertEquals(listOf(SkipReason.NOT_TOTP, SkipReason.NOT_TOTP, SkipReason.UNSUPPORTED_SETTINGS), r.skipped.map { it.reason })
        assertTrue(r.skipped[0].label.contains("Counter Co"))
        assertFalse(Importer.isEncryptedFile(bytes("aegis_plain.json")))
    }

    @Test fun aegisEncryptedRealSettings() {
        assertTrue(Importer.isEncryptedFile(bytes("aegis_encrypted.json")))
        expectFull(Importer.readFile(bytes("aegis_encrypted.json"), password), ImportFormat.AEGIS)
    }

    @Test fun aegisEncryptedNeedsTheRightPassword() {
        val f = bytes("aegis_encrypted_fast.json")
        assertEquals(Kind.NEEDS_PASSWORD, assertThrows(ImportFailure::class.java) { Importer.readFile(f, null) }.kind)
        assertEquals(Kind.WRONG_PASSWORD, assertThrows(ImportFailure::class.java) { Importer.readFile(f, "not it") }.kind)
        assertEquals(3, Importer.readFile(f, password).accounts.size)
    }

    @Test fun twoFasPlainAndEncrypted() {
        val plain = Importer.readFile(bytes("twofas_plain.2fas"), null)
        expectFull(plain, ImportFormat.TWOFAS)
        assertEquals(listOf(SkipReason.NOT_TOTP, SkipReason.NOT_TOTP), plain.skipped.map { it.reason })
        val f = bytes("twofas_encrypted.2fas")
        assertTrue(Importer.isEncryptedFile(f))
        assertEquals(Kind.NEEDS_PASSWORD, assertThrows(ImportFailure::class.java) { Importer.readFile(f, null) }.kind)
        assertEquals(Kind.WRONG_PASSWORD, assertThrows(ImportFailure::class.java) { Importer.readFile(f, "not it") }.kind)
        expectFull(Importer.readFile(f, password), ImportFormat.TWOFAS)
    }

    @Test fun googleSingleQr() {
        val r = Importer.readGoogleMigration(text("google_single.txt"))
        expectFull(r, ImportFormat.GOOGLE_AUTHENTICATOR)
        assertEquals(2, r.accounts.size)
        assertEquals(listOf(SkipReason.NOT_TOTP, SkipReason.UNSUPPORTED_SETTINGS), r.skipped.map { it.reason }) // HOTP, MD5
        assertEquals(ImportBatch(0, 1, 42), r.batch)
    }

    @Test fun googleBatches() {
        val a = Importer.readGoogleMigration(text("google_batch_1_of_2.txt"))
        val b = Importer.readGoogleMigration(text("google_batch_2_of_2.txt"))
        assertEquals(ImportBatch(0, 2, 7), a.batch)
        assertEquals(ImportBatch(1, 2, 7), b.batch)
        assertEquals(TotpParameters(s2, OtpAlgorithm.SHA512, 6, 30), b.accounts.single().parameters)
    }

    @Test fun garbageIsRefusedCleanly() {
        for (junk in listOf("".toByteArray(), "hello".toByteArray(), "{}".toByteArray(), "[1,2,3]".toByteArray(), "{\"version\":1}".toByteArray(), ByteArray(300) { it.toByte() })) {
            assertThrows(ImportFailure::class.java) { Importer.readFile(junk, null) }
        }
        assertEquals(Kind.TOO_LARGE, assertThrows(ImportFailure::class.java) { Importer.readFile(ByteArray(Importer.MAX_FILE_SIZE + 1), null) }.kind)
        for (bad in listOf("otpauth-migration://offline", "otpauth-migration://offline?data=%%%", "otpauth-migration://offline?data=AAAA", "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP", "https://example.com")) {
            assertThrows(bad, ImportFailure::class.java) { Importer.readGoogleMigration(bad) }
        }
    }

    /** Fuzz: flipping any byte of an encrypted export never crashes and never silently imports different data. */
    @Test fun tamperedEncryptedFilesNeverCrash() {
        val original = bytes("twofas_encrypted.2fas")
        val rnd = java.util.Random(7)
        repeat(300) {
            val bad = original.copyOf().also { b -> val i = rnd.nextInt(b.size); b[i] = (b[i].toInt() xor (1 + rnd.nextInt(255))).toByte() }
            try {
                val r = Importer.readFile(bad, password)
                // Allowed: the same accounts (a harmless byte, e.g. JSON spacing, changed) or nothing at all
                // (e.g. the "servicesEncrypted" key was renamed). Never different accounts.
                val got = names(r)
                assertTrue("tamper changed the imported accounts: $got", got.isEmpty() || got == names(Importer.readFile(original, password)))
            } catch (_: ImportFailure) {
            }
        }
    }

    /** Fuzz: random Google payloads never crash. */
    @Test fun randomGooglePayloadsNeverCrash() {
        val rnd = java.util.Random(11)
        repeat(3000) {
            val b = ByteArray(rnd.nextInt(120)).also { rnd.nextBytes(it) }
            val uri = "otpauth-migration://offline?data=" + java.net.URLEncoder.encode(java.util.Base64.getEncoder().encodeToString(b), "UTF-8")
            try { Importer.readGoogleMigration(uri) } catch (_: ImportFailure) { }
        }
    }

    @Test fun tooManyEntriesRefused() {
        val entry = """{"type":"totp","uuid":"u","name":"n","issuer":"i","info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA1","digits":6,"period":30}}"""
        val json = """{"version":1,"header":{"slots":null,"params":null},"db":{"version":3,"entries":[${List(Importer.MAX_ENTRIES + 1) { entry }.joinToString(",")}],"groups":[]}}"""
        assertEquals(Kind.TOO_LARGE, assertThrows(ImportFailure::class.java) { Importer.readFile(json.toByteArray(), null) }.kind)
    }
}
