package app.projectvault.android

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import app.projectvault.android.vault.VaultManager
import app.projectvault.android.vault.VaultStore
import app.projectvault.android.vault.WrongPasswordException
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The vault with PRODUCTION Argon2 settings, on real Android storage (atomic rename, fsync, memory). */
@RunWith(AndroidJUnit4::class)
class VaultOnDeviceTest {
    private lateinit var dir: File

    @Before fun setUp() {
        dir = File(InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir, "vault-device-test").apply { deleteRecursively() }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun createAddUnlockWithProductionSettings() {
        val password = "device test pass phrase"
        val manager = VaultManager(VaultStore(dir)) // default = production Argon2 settings
        var t = System.nanoTime()
        manager.create(password).use { s ->
            Log.i("PVBench", "create ms=${(System.nanoTime() - t) / 1_000_000}")
            s.add(ProvisioningData("Device Test Co", "tester", TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP"))))
        }
        assertFalse(String(File(dir, "vault.pv").readBytes(), Charsets.ISO_8859_1).contains("Device Test Co"))
        t = System.nanoTime()
        manager.unlock(password).use { s ->
            Log.i("PVBench", "unlock ms=${(System.nanoTime() - t) / 1_000_000}")
            assertEquals(listOf("Device Test Co"), s.accounts.map { it.issuer })
        }
        assertThrows(WrongPasswordException::class.java) { manager.unlock("wrong pass phrase!!") }
    }
}
