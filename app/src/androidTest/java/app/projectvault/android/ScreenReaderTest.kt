package app.projectvault.android

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
private val isLiveRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

/**
 * TalkBack pass (2026-12-12), checked from the accessibility tree the screen reader reads. Each case
 * is a problem found in that pass: repeated buttons that didn't say which account they belong to,
 * a code that was re-read every second, titles that weren't headings, and errors that weren't spoken.
 */
@RunWith(AndroidJUnit4::class)
class ScreenReaderDashboardTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, accounts = listOf("Alpha Bank", "Beta Mail"))
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun repeatedButtonsNameTheirAccount() {
        rule.waitForText("Alpha Bank")
        rule.onNodeWithContentDescription("Manage Alpha Bank").assertExists()
        rule.onNodeWithContentDescription("Manage Beta Mail").assertExists()
        rule.onNodeWithContentDescription("Show code for Beta Mail").assertExists()
        rule.onNodeWithContentDescription("Show code for Alpha Bank").performClick()
        rule.onNodeWithContentDescription("Hide code for Alpha Bank").assertExists()
        rule.onNodeWithContentDescription("Copy code for Alpha Bank").assertExists()
    }

    @Test fun theCodeIsAnnouncedOnlyWhenItChanges() {
        rule.waitForText("Alpha Bank")
        rule.onNodeWithContentDescription("Show code for Alpha Bank").performClick()
        rule.waitForText("Copy")
        // The spoken code must not contain the countdown, or the screen reader repeats it every second.
        val live = rule.onAllNodes(isLiveRegion).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") }
            .filter { it.startsWith("Code ") }
        assertEquals("exactly one spoken code: $live", 1, live.size)
        assertFalse("the code's spoken text has a countdown in it: ${live[0]}", live[0].contains("second"))
    }

    @Test fun theCountdownIsReadOnceAndInFullWords() {
        rule.waitForText("Alpha Bank")
        rule.onNodeWithContentDescription("Show code for Alpha Bank").performClick()
        rule.waitForText("Copy")
        // The bar repeats the countdown, so it is hidden from the screen reader.
        rule.onAllNodesWithContentDescription("until the code changes", substring = true).assertCountEquals(0)
        val spoken = rule.onAllNodes(hasContentDescription("Changes in", substring = true)).fetchSemanticsNodes()
        assertEquals(1, spoken.size)
        val text = spoken[0].config.getOrNull(SemanticsProperties.ContentDescription)!!.joinToString(" ")
        assertTrue("says seconds in full: $text", Regex("Changes in \\d+ seconds?\\. Hides in \\d+ seconds?\\.").matches(text))
    }

    @Test fun screenTitlesAreHeadings() {
        rule.waitForText("Alpha Bank")
        rule.onAllNodes(hasText("Accounts") and isHeading).assertCountEquals(1)
        rule.onNodeWithText("Security").performClick()
        rule.onAllNodes(hasText("Security") and isHeading).assertCountEquals(1)
    }
}

@RunWith(AndroidJUnit4::class)
class ScreenReaderUnlockTest {
    private val state = VaultStateRule(VaultStateRule.Start.LOCKED)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun showButtonSaysWhichPasswordItReveals() {
        rule.onNodeWithContentDescription("Show master password").assertExists()
    }

    @Test fun aWrongPasswordIsSpokenWhenItAppears() {
        rule.onNodeWithTag("unlock-password").performTextInput("not the right password")
        rule.onNodeWithTag("unlock").performClick()
        rule.waitForTag("unlock-message")
        rule.onNodeWithTag("unlock-message").assert(isLiveRegion)
    }
}
