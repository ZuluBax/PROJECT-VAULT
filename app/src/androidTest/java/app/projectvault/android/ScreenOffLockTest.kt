package app.projectvault.android

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.data.LockTimeout
import app.projectvault.android.data.VaultState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Feature: lock immediately when the screen turns off, even if auto-lock is set to a long delay. */
@RunWith(AndroidJUnit4::class)
class ScreenOffLockTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, configure = { it.lockTimeout = LockTimeout.MINUTES_5 })
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun screenOffLocksImmediatelyDespiteLongAutoLock() {
        rule.waitForText("Accounts")
        assertTrue(state.container.vault.state.value == VaultState.Unlocked)
        // Simulate the screen turning off (what the Application's receiver reacts to).
        rule.runOnUiThread { state.container.vault.onScreenOff() }
        rule.waitUntil(3_000) { state.container.vault.state.value is VaultState.Locked }
        assertTrue("locked immediately on screen off", state.container.vault.state.value is VaultState.Locked)
    }
}
