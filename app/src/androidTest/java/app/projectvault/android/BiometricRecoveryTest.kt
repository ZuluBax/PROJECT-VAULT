package app.projectvault.android

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.keystore.BiometricKeys
import app.projectvault.android.security.strongBiometricsAvailable
import app.projectvault.android.vault.EncryptedKey
import app.projectvault.android.vault.VaultManager
import app.projectvault.android.vault.VaultStore
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Spec §3.2 / threat model R7 through the real app: the vault has a biometric slot but the Keystore
 * key is gone (what Android does after a new fingerprint or a removed screen lock). The app must
 * explain, unlock with the master password, remove the dead slot, and never touch the password slot.
 */
@RunWith(AndroidJUnit4::class)
class BiometricRecoveryTest {
    private val state = VaultStateRule(VaultStateRule.Start.LOCKED)
    private var passwordSlotBefore = ByteArray(0)
    private val deadSlot = object : ExternalResource() {
        override fun before() {
            val key = ByteArray(32).also { SecureRandom().nextBytes(it) } // stands in for a key Android has since destroyed
            VaultManager(VaultStore(state.container.vaultDirectory)).unlock(TEST_PASSWORD).use { s ->
                s.enableBiometric(BiometricKeys.DEFAULT_ALIAS) { plaintext, aad ->
                    val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")); updateAAD(aad) }
                    EncryptedKey(c.iv, c.doFinal(plaintext))
                }
            }
            BiometricKeys().deleteKey()
            passwordSlotBefore = passwordSlotBytes()
            state.container.vault.refresh()
        }
    }
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(deadSlot).around(rule)

    /** The password slot = everything from the first slot up to the biometric slot (format: see VaultFormat.kt). */
    private fun passwordSlotBytes(): ByteArray {
        val bytes = File(state.container.vaultDirectory, "vault.pv").readBytes()
        val len = ((bytes[24].toInt() and 0xff) shl 24) or ((bytes[25].toInt() and 0xff) shl 16) or ((bytes[26].toInt() and 0xff) shl 8) or (bytes[27].toInt() and 0xff)
        return bytes.copyOfRange(23, 28 + len)
    }

    @Test fun deadBiometricKeyRecoversWithPassword() {
        val manager = VaultManager(VaultStore(state.container.vaultDirectory))
        assertTrue("slot present before", manager.biometricSlot() != null)
        rule.waitForText("Locked")
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        if (strongBiometricsAvailable(context)) {
            // With a fingerprint enrolled the app tries biometrics first and must explain instead of failing silently.
            rule.waitUntil(15_000) {
                rule.onAllNodes(androidx.compose.ui.test.hasText("Fingerprint unlock was reset", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        rule.onNodeWithTag("unlock-password").performTextInput(TEST_PASSWORD)
        rule.onNodeWithTag("unlock").performClick()
        rule.waitForText("Accounts")
        val removed = runCatching { rule.waitUntil(10_000) { manager.biometricSlot() == null } }.isSuccess
        assertTrue(
            "slot not removed: keyExists=${BiometricKeys().hasKey()} notice=${state.container.vault.notice.value} " +
                "biometricsAvailable=${strongBiometricsAvailable(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext)}",
            removed,
        )
        assertNull("dead slot removed", manager.biometricSlot())
        assertTrue(state.container.vault.notice.value!!.contains("Fingerprint unlock was turned off"))
        rule.waitForText("Fingerprint unlock was turned off because your phone's fingerprints or screen lock changed. You can turn it on again on the Security screen.")
        // The password slot is byte-for-byte unchanged (slot count byte aside).
        val after = File(state.container.vaultDirectory, "vault.pv").readBytes()
        assertEquals(1, after[22].toInt())
        assertArrayEquals(passwordSlotBefore, passwordSlotBytes())
    }
}
