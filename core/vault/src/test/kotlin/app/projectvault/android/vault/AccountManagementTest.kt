package app.projectvault.android.vault

import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class AccountManagementTest {
    private val fast = Argon2Params(64, 1, 1)
    private val password = "correct horse battery staple"
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("mgmt-test").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun manager() = VaultManager(VaultStore(dir), fast)
    private fun data(issuer: String) = ProvisioningData(issuer, "user", TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP")))
    private fun names(s: VaultSession) = s.accounts.map { it.issuer }

    @Test fun editNamesAndColourPersists() {
        val id = manager().create(password).use { it.add(data("Old Name")).id }
        manager().unlock(password).use { it.update(id, "New Name", "new user", colour = 5) }
        manager().unlock(password).use { s ->
            val a = s.accounts.single()
            assertEquals("New Name", a.issuer)
            assertEquals("new user", a.accountName)
            assertEquals(5, a.colour)
            assertEquals(TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP")), a.totp) // secret untouched
        }
    }

    @Test fun editIsValidated() {
        manager().create(password).use { s ->
            val id = s.add(data("A")).id
            assertThrows(IllegalArgumentException::class.java) { s.update(id, "", "", 0) }
            assertThrows(IllegalArgumentException::class.java) { s.update(id, "Bank‮evil", "x", 0) }
            assertThrows(IllegalArgumentException::class.java) { s.update(id, "A", "x", Account.COLOUR_COUNT) }
            assertEquals("unchanged after rejected edits", "A", s.accounts.single().issuer)
        }
    }

    @Test fun reorderPersists() {
        manager().create(password).use { s -> s.add(data("A")); s.add(data("B")); s.add(data("C")) }
        manager().unlock(password).use { s ->
            val c = s.accounts[2].id
            s.move(c, 0)
            assertEquals(listOf("C", "A", "B"), names(s))
            s.move(c, 2)
            assertEquals(listOf("A", "B", "C"), names(s))
            s.move(s.accounts[0].id, 99) // clamped to the end
            assertEquals(listOf("B", "C", "A"), names(s))
        }
        manager().unlock(password).use { assertEquals(listOf("B", "C", "A"), names(it)) }
    }

    @Test fun unknownIdsAreHarmless() {
        manager().create(password).use { s ->
            s.add(data("A"))
            assertFalse(s.update("no-such-id", "x", "y", 0))
            assertFalse(s.move("no-such-id", 0))
        }
    }

    /** Vaults written by Phase 3/4 (body version 1, no colours) must still open, with the default colour. */
    @Test fun readsVersion1Bodies() {
        val secret = Base32.decode("JBSWY3DPEHPK3PXP")
        val v1 = ByteWriter().u8(1).u32(1)
            .string("0f1e2d3c-0000-4000-8000-000000000001").string("Legacy Co").string("old@example.com")
            .u8(2).u8(8).u16(60).shortBytes(secret).toByteArray()
        val a = VaultBody.decode(v1).single()
        assertEquals("Legacy Co", a.issuer)
        assertEquals(0, a.colour)
        assertEquals(TotpParameters(secret, OtpAlgorithm.SHA256, 8, 60), a.totp)
    }

    @Test fun newBodiesRoundTripColours() {
        val a = Account("0f1e2d3c-0000-4000-8000-000000000002", "X", "y", TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP")), colour = 7)
        assertEquals(7, VaultBody.decode(VaultBody.encode(listOf(a))).single().colour)
    }

    @Test fun badColourInBodyRejected() {
        val bytes = ByteWriter().u8(2).u32(1)
            .string("0f1e2d3c-0000-4000-8000-000000000003").string("X").string("y")
            .u8(1).u8(6).u16(30).shortBytes(Base32.decode("JBSWY3DPEHPK3PXP")).u8(200).toByteArray()
        assertThrows(VaultCorruptedException::class.java) { VaultBody.decode(bytes) }
    }

    /** Imports add everything in ONE verified save: a crash mid-way adds nothing (never half an import). */
    @Test fun addAllIsAllOrNothing() {
        val store = VaultStore(dir)
        VaultManager(store, fast).create(password).use { s ->
            s.add(data("Existing"))
            val added = s.addAll(listOf(data("A"), data("B"), data("C")))
            assertEquals(3, added.size)
            assertEquals(listOf("Existing", "A", "B", "C"), names(s))
            store.beforeCommit = { throw IllegalStateException("simulated crash") }
            assertThrows(IllegalStateException::class.java) { s.addAll(listOf(data("D"), data("E"))) }
            assertEquals(listOf("Existing", "A", "B", "C"), names(s))
        }
        manager().unlock(password).use { assertEquals(listOf("Existing", "A", "B", "C"), names(it)) }
    }
}
