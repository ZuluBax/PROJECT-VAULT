package app.projectvault.android.vault

import app.projectvault.android.vault.importing.ImportFormat
import app.projectvault.android.vault.importing.Importer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Compatibility with files made by Aegis itself. Those files are GPL-3.0, so they are NOT in this repo:
 * download aegis_plain.json and aegis_encrypted.json (password "test") from the Aegis repository's
 * app/src/test/resources/.../importers folder and run with AEGIS_SAMPLES=<that folder>.
 */
class AegisOfficialSamplesTest {
    private val dir = System.getenv("AEGIS_SAMPLES")?.let(::File)

    @Test fun officialPlainAndEncryptedFilesImportTheSameAccounts() {
        assumeTrue("set AEGIS_SAMPLES to run", dir != null && File(dir, "aegis_plain.json").isFile)
        val plain = Importer.readFile(File(dir, "aegis_plain.json").readBytes(), null)
        val encrypted = Importer.readFile(File(dir, "aegis_encrypted.json").readBytes(), "test")
        assertEquals(ImportFormat.AEGIS, plain.format)
        assertTrue("some accounts imported", plain.accounts.isNotEmpty())
        assertEquals(plain.accounts.map { it.issuer + "|" + it.accountName }, encrypted.accounts.map { it.issuer + "|" + it.accountName })
        assertEquals(plain.accounts.map { it.parameters }, encrypted.accounts.map { it.parameters })
        println("AEGIS_SAMPLES: imported=${plain.accounts.size} skipped=${plain.skipped.map { it.reason }}")
    }
}
