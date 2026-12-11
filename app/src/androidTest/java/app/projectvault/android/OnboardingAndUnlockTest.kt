package app.projectvault.android

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.data.VaultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingTest {
    private val state = VaultStateRule(VaultStateRule.Start.NO_VAULT)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun createVaultFromScratch() {
        rule.onNodeWithText("Welcome").assertExists()
        rule.onNodeWithText("Continue").performClick()

        rule.onNodeWithTag("new-password").performTextInput("too short")
        rule.onNodeWithTag("confirm-password").performTextInput("too short")
        rule.onNodeWithTag("password-continue").performClick()
        // The live strength meter also shows this hint, so there can be more than one node with it.
        assertTrue(rule.onAllNodesWithText("Use at least 12 characters.").fetchSemanticsNodes().isNotEmpty())

        rule.onNodeWithTag("new-password").performTextInput(" but now long enough")
        rule.onNodeWithTag("confirm-password").performTextInput(" but different")
        rule.onNodeWithTag("password-continue").performClick()
        rule.onNodeWithText("The two passwords don't match.").assertExists()

        rule.onNodeWithTag("confirm-password").performTextInput("x") // still different
        rule.onNodeWithTag("password-continue").performClick()
        rule.onNodeWithText("The two passwords don't match.").assertExists()
    }

    @Test fun recoveryWarningMustBeAcknowledged() {
        rule.onNodeWithText("Continue").performClick()
        rule.onNodeWithTag("new-password").performTextInput("onboarding pass phrase")
        rule.onNodeWithTag("confirm-password").performTextInput("onboarding pass phrase")
        rule.onNodeWithTag("password-continue").performClick()
        rule.onNodeWithTag("create-vault").assertIsNotEnabled()
        rule.onNodeWithTag("understood").performClick()
        rule.onNodeWithTag("create-vault").performClick()
        // Phones with biometrics get the offer; others go straight to the dashboard.
        rule.waitUntil(30_000) {
            rule.onAllNodes(hasText("Not now")).fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodes(hasText("Accounts")).fetchSemanticsNodes().isNotEmpty()
        }
        if (rule.onAllNodes(hasText("Not now")).fetchSemanticsNodes().isNotEmpty()) rule.onNodeWithText("Not now").performClick()
        rule.waitForText("Accounts")
        assertTrue(state.container.vaultDirectory.resolve("vault.pv").isFile)
        assertTrue(state.container.vault.state.value == VaultState.Unlocked)
    }
}

@RunWith(AndroidJUnit4::class)
class UnlockTest {
    private val state = VaultStateRule(VaultStateRule.Start.LOCKED)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun wrongThenRightPassword() {
        rule.onNodeWithText("Locked").assertExists()
        rule.onNodeWithTag("unlock-password").performTextInput("not the right password")
        rule.onNodeWithTag("unlock").performClick()
        rule.waitForText("Incorrect password.")
        assertFalse(state.container.vault.state.value == VaultState.Unlocked)
        rule.onNodeWithTag("unlock-password").performTextInput(TEST_PASSWORD)
        rule.onNodeWithTag("unlock").performClick()
        rule.waitForText("Accounts")
    }

    /** Threat model R3: the sixth wrong password in a row starts a wait, and the button is disabled. */
    @Test fun repeatedWrongPasswordsAreThrottled() {
        repeat(5) {
            rule.onNodeWithTag("unlock-password").performTextInput("wrong password number $it")
            rule.onNodeWithTag("unlock").performClick()
            rule.waitForTag("unlock")
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("unlock-wait").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("unlock-wait").assertTextContains("Too many wrong attempts. Try again in", substring = true)
        rule.onNodeWithTag("unlock").assertIsNotEnabled()
        // Even the RIGHT password is refused during the wait (e.g. after restarting the app, when the
        // button is enabled again): the check happens in the controller, not just in the UI.
        val outcome = kotlinx.coroutines.runBlocking { state.container.vault.unlockWithPassword(TEST_PASSWORD) }
        assertTrue("got $outcome", outcome is app.projectvault.android.data.AuthOutcome.Throttled)
        assertFalse(state.container.vault.state.value == VaultState.Unlocked)
    }

    /**
     * Tester bug (2026-12-11): after closing and reopening the app during the wait, the timer vanished and
     * Unlock was enabled again, so attempts looked like they went through (they were refused unchecked).
     * The reopened screen must show the remaining wait and keep the button disabled.
     */
    @Test fun reopeningTheAppKeepsTheWaitOnScreen() {
        repeat(5) {
            rule.onNodeWithTag("unlock-password").performTextInput("wrong password number $it")
            rule.onNodeWithTag("unlock").performClick()
            rule.waitForTag("unlock")
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("unlock-wait").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("unlock-wait").assertTextContains("Too many wrong attempts. Try again in", substring = true)
        val failures = state.container.vault.failedAttempts
        rule.activityRule.scenario.recreate() // the screen is built again from scratch, as after reopening
        rule.waitForTag("unlock")
        rule.onNodeWithTag("unlock").assertIsNotEnabled()
        rule.onNodeWithTag("unlock-wait").assertExists()
        assertEquals("no attempt was made or counted", failures, state.container.vault.failedAttempts)
    }
}
