package app.projectvault.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.Totp
import app.projectvault.android.totp.TotpParameters
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualEntryFlowTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(VaultStateRule(VaultStateRule.Start.UNLOCKED)).around(compose)
    private val rule get() = compose

    private val secret = "JBSWY3DPEHPK3PXP"

    private fun openManualEntry() {
        rule.onNodeWithText("Add account").performClick()
        rule.onNodeWithText("Enter setup key manually").performClick()
    }

    @Test fun addAccountShowsPreviewThenHiddenCodeThenRevealsCorrectCode() {
        openManualEntry()
        rule.onNodeWithTag("issuer").performTextInput("Flow Test Co")
        rule.onNodeWithTag("account").performTextInput("flow@example.com")
        rule.onNodeWithTag("secret").performTextInput("jbsw y3dp ehpk 3pxp") // typed the way people copy it
        rule.onNodeWithTag("check").performClick()

        // Preview appears before saving, and does not show the secret.
        rule.onNodeWithText("Check the details before saving").assertIsDisplayed()
        rule.onNodeWithText("Flow Test Co").assertIsDisplayed()
        assertTrue(rule.onAllNodes(hasText(secret, substring = true)).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Save account").performClick()
        rule.waitForText("Accounts")

        // Dashboard: code hidden by default.
        rule.onNodeWithText("Flow Test Co").assertIsDisplayed()
        val hiddenBefore = rule.onAllNodesWithContentDescription("Code hidden").fetchSemanticsNodes().size
        assertTrue(hiddenBefore >= 1)

        // Reveal: the shown code must be the real RFC 6238 code for "now" (allowing a step boundary).
        rule.onNodeWithText("Show code").performClick()
        val params = TotpParameters(Base32.decode(secret))
        val now = System.currentTimeMillis() / 1000
        val candidates = listOf(now - 30, now, now + 30).map { Totp.generate(params, it).chunked(3).joinToString(" ") }
        assertTrue(
            "displayed code should be one of $candidates",
            candidates.any { rule.onAllNodes(hasText(it)).fetchSemanticsNodes().isNotEmpty() },
        )

        // Spec §2.1: leaving the app hides revealed codes.
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertTrue(candidates.all { rule.onAllNodes(hasText(it)).fetchSemanticsNodes().isEmpty() })
        rule.onNodeWithText("Show code").assertIsDisplayed()
    }

    @Test fun invalidEntryShowsErrorsAndSavesNothing() {
        openManualEntry()
        rule.onNodeWithTag("issuer").performTextInput("Bad Co")
        rule.onNodeWithTag("secret").performTextInput("JBSWY3DPEHPK3PX1")
        rule.onNodeWithTag("check").performClick()
        rule.onNodeWithText("The secret key can only contain the letters A to Z and the numbers 2 to 7.").assertIsDisplayed()
        assertTrue(rule.onAllNodes(hasText("Check the details before saving")).fetchSemanticsNodes().isEmpty())
    }
}
