package app.projectvault.android

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Our own accessibility checks on every main screen (WCAG 2.2 AA 4.1.2 "name, role, value" and
 * 2.5.8 "target size"). Every tappable element must have a spoken label and a touch area of at
 * least 48 dp (Android's guideline; stricter than WCAG's 24 px). Colour contrast is in ContrastTest.
 *
 * Google's Accessibility Test Framework was tried first, but it didn't flag an unlabelled button or
 * 20 dp swatches in mutation checks, so it was removed rather than trusted.
 */
fun ComposeTestRule.assertTappablesAccessible(screen: String) {
    waitForIdle()
    val minPx = 48f * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density - 1f
    val nodes = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
    assertTrue("$screen: found no tappable elements (is the screen showing?)", nodes.isNotEmpty())
    for (node in nodes) {
        // Scrolled fully off-screen: nothing to measure right now (it's checked when scrolled into view).
        if (node.boundsInRoot.width <= 0f || node.boundsInRoot.height <= 0f) continue
        val c = node.config
        val label = listOfNotNull(
            c.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
            c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
            c.getOrNull(SemanticsProperties.EditableText)?.text?.takeIf { c.getOrNull(SemanticsProperties.Text) != null },
        ).joinToString(" ").trim()
        assertTrue("$screen: a tappable element has no spoken label (bounds ${node.boundsInRoot})", label.isNotEmpty())
        val touch = node.touchBoundsInRoot
        assertTrue(
            "$screen: '$label' touch area ${touch.width.toInt()}x${touch.height.toInt()} px is under 48 dp",
            touch.width >= minPx && touch.height >= minPx,
        )
    }
}

@RunWith(AndroidJUnit4::class)
class AccessibilityUnlockedTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, accounts = listOf("Alpha Bank", "Beta Mail"))
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun mainScreens() {
        rule.waitForText("Alpha Bank")
        rule.assertTappablesAccessible("dashboard")
        rule.onAllNodesWithText("Show code")[0].performClick()
        rule.assertTappablesAccessible("dashboard with a code showing")
        rule.onAllNodesWithText("Manage")[0].performClick()
        rule.assertTappablesAccessible("manage account")
        pressBack()
        rule.onNodeWithText("Security").performClick()
        rule.assertTappablesAccessible("security centre")
        pressBack()
        rule.onNodeWithText("Settings").performClick()
        rule.assertTappablesAccessible("settings")
        pressBack()
        rule.onNodeWithText("Add account").performClick()
        rule.assertTappablesAccessible("add account")
        rule.onNodeWithText("Enter setup key manually").performClick()
        rule.assertTappablesAccessible("manual entry")
    }
}

@RunWith(AndroidJUnit4::class)
class AccessibilitySetupTest {
    private val state = VaultStateRule(VaultStateRule.Start.NO_VAULT)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun setupScreens() {
        rule.waitForText("Welcome")
        rule.assertTappablesAccessible("welcome")
        rule.onNodeWithText("Continue").performClick()
        rule.assertTappablesAccessible("create password")
    }
}

@RunWith(AndroidJUnit4::class)
class AccessibilityUnlockTest {
    private val state = VaultStateRule(VaultStateRule.Start.LOCKED)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun unlockScreen() {
        rule.waitForText("Locked")
        rule.assertTappablesAccessible("unlock")
    }
}
