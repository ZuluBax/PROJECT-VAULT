package app.projectvault.android

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.data.AuthOutcome
import app.projectvault.android.data.KdfProfile
import app.projectvault.android.data.VaultState
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Feature 3 (wipe after N wrong passwords) and Feature 4 (maximum KDF profile). */
@RunWith(AndroidJUnit4::class)
class WipeTest {
    private val state = VaultStateRule(VaultStateRule.Start.LOCKED, configure = { it.wipeAfterFailures = 10 })
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun vaultIsErasedAfterTheConfiguredNumberOfWrongPasswords() = runBlocking {
        val vault = state.container.vault
        assertTrue(File(state.container.vaultDirectory, "vault.pv").isFile)
        var last: AuthOutcome = AuthOutcome.WrongPassword
        repeat(10) {
            // Skip the throttle's growing wait between attempts (in real use the attacker must wait it out).
            state.container.preferences.throttleStore.lastFailureAtMillis = 0
            last = vault.unlockWithPassword("definitely not the password $it")
        }
        assertEquals(AuthOutcome.Wiped, last)
        assertFalse("vault file erased", File(state.container.vaultDirectory, "vault.pv").exists())
        assertTrue(vault.state.value is VaultState.NoVault)
        // Nothing left on disk: the correct password can no longer unlock anything. The app now shows onboarding.
    }
}

@RunWith(AndroidJUnit4::class)
class MaximumKdfTest {
    private val state = VaultStateRule(VaultStateRule.Start.NO_VAULT, configure = { it.kdfProfile = KdfProfile.MAXIMUM })
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun maximumProfileCreatesAStrongerVaultThatStillUnlocks() = runBlocking {
        val vault = state.container.vault
        assertEquals(AuthOutcome.Success, vault.create("a strong unique passphrase 2026"))
        // The password slot uses the Maximum settings (more passes than the standard default).
        assertTrue("uses maximum KDF", vault.passwordProtection!!.passes >= 4)
        vault.lock()
        assertEquals(AuthOutcome.Success, vault.unlockWithPassword("a strong unique passphrase 2026"))
    }
}
