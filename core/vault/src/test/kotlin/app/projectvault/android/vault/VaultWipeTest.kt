package app.projectvault.android.vault

import app.projectvault.android.crypto.Argon2Params
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VaultWipeTest {
    private val fast = Argon2Params(64, 1, 1)
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("wipe").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun deleteVaultErasesTheFileAndMakesItUnopenable() {
        val m = VaultManager(VaultStore(dir), fast)
        m.create("correct horse battery staple").close()
        assertTrue(File(dir, "vault.pv").isFile)
        m.deleteVault()
        assertFalse(File(dir, "vault.pv").exists())
        assertFalse(m.exists())
        assertThrows(NoVaultException::class.java) { m.unlock("correct horse battery staple") }
    }
}
