package app.projectvault.android

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.data.VaultState
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoLockTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    /** Spec §2.3 default: leaving the app locks it, wipes secrets, and accounts survive on disk. */
    @Test fun leavingTheAppLocksAndWipes() {
        val account = runBlocking {
            state.container.vault.add(ProvisioningData("Persisted Co", "p", TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP"))))
        }
        rule.waitForText("Persisted Co")

        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED) // app in background
        Thread.sleep(2_000) // ProcessLifecycleOwner reports "stopped" after ~700 ms
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        rule.waitForText("Locked")
        assertTrue(state.container.vault.state.value is VaultState.Locked)
        assertTrue(rule.onAllNodes(hasText("Persisted Co")).fetchSemanticsNodes().isEmpty())
        assertArrayEquals("secret wiped from memory", ByteArray(10), account.totp.secretCopy())

        rule.onNodeWithTag("unlock-password").performTextInput(TEST_PASSWORD)
        rule.onNodeWithTag("unlock").performClick()
        rule.waitForText("Persisted Co")
        assertEquals(1, state.container.vault.accounts.value.size)
    }

    /** Opening the system file picker sends us to the background: a short, one-time grace, never longer. */
    @Test fun filePickerGraceDelaysButStillLocks() {
        rule.waitForText("Accounts")
        state.container.vault.expectBackgroundFor(seconds = 6)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        Thread.sleep(2_500)
        assertTrue("still unlocked during the grace", state.container.vault.state.value == VaultState.Unlocked)
        Thread.sleep(6_000)
        assertTrue("locked once the grace ran out", state.container.vault.state.value is VaultState.Locked)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }
}
