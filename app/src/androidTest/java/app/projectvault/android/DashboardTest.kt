package app.projectvault.android

import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.Totp
import app.projectvault.android.totp.TotpParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DashboardTest {
    private val state = VaultStateRule(
        VaultStateRule.Start.UNLOCKED,
        accounts = listOf("Alpha Bank", "Beta Mail", "Café Club"),
        configure = { it.revealSeconds = 10; it.clipboardClearSeconds = 15 },
    )
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    private fun visibleCodes(): Int = rule.onAllNodes(hasContentDescription("Code ", substring = true) and !hasContentDescription("Code hidden")).fetchSemanticsNodes().size
    private fun hiddenCodes(): Int = rule.onAllNodes(hasContentDescription("Code hidden")).fetchSemanticsNodes().size
    private fun currentCodes(): List<String> {
        val p = TotpParameters(Base32.decode(TEST_SECRET))
        val now = System.currentTimeMillis() / 1000
        return listOf(now - 30, now, now + 30).map { Totp.generate(p, it) }
    }

    @Test fun searchFilters() {
        rule.waitForText("Alpha Bank")
        rule.onNodeWithTag("search").performTextInput("cafe")
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Alpha Bank")).fetchSemanticsNodes().isEmpty() }
        assertTrue(rule.onAllNodes(hasText("Café Club")).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodes(hasText("Beta Mail")).fetchSemanticsNodes().isEmpty())
    }

    /** Spec §2.1: all hidden at first, one at a time, auto-hide after the chosen time (10 s here). */
    @Test fun oneCodeAtATimeThenAutoHide() {
        rule.waitForText("Alpha Bank")
        assertEquals(3, hiddenCodes())
        assertEquals(0, visibleCodes())
        rule.onAllNodesWithText("Show code")[0].performClick()
        rule.waitUntil(3_000) { visibleCodes() == 1 }
        rule.onAllNodesWithText("Show code")[1].performClick() // revealing another hides the first
        rule.waitUntil(3_000) { visibleCodes() == 1 && hiddenCodes() == 2 }
        Thread.sleep(11_000)
        rule.waitUntil(3_000) { visibleCodes() == 0 }
        assertEquals(3, hiddenCodes())
    }

    /** R9: copied code is the real one, marked sensitive, and cleared after the chosen time (15 s here). */
    @Test fun copyMarksSensitiveAndClears() {
        rule.waitForText("Alpha Bank")
        rule.onAllNodesWithText("Show code")[0].performClick()
        rule.onNodeWithText("Copy").performClick()
        rule.waitForText("Code copied. The clipboard clears in 15 seconds.")
        val clipboard = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(ClipboardManager::class.java)
        var copied: String? = null
        var sensitive = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val clip = clipboard.primaryClip!!
            copied = clip.getItemAt(0).text.toString()
            sensitive = clip.description.extras?.getBoolean(
                if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE",
            ) == true
        }
        assertTrue("copied '$copied' is a current code", copied in currentCodes())
        assertTrue("marked sensitive", sensitive)
        Thread.sleep(16_000)
        var after: CharSequence? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { after = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text }
        assertFalse("clipboard still holds the code", after?.toString() in currentCodes())
    }

    /** R23: taps are ignored while another app's window covers ours. */
    @Test fun overlayTapsAreFiltered() {
        rule.activityRule.scenario.onActivity { assertTrue(it.window.decorView.filterTouchesWhenObscured) }
    }
}

@RunWith(AndroidJUnit4::class)
class AccountManagementUiTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, accounts = listOf("First Co", "Second Co"))
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    private fun issuers() = state.container.vault.accounts.value.map { it.issuer }

    @Test fun renameAndRecolourPersist() {
        rule.waitForText("First Co")
        rule.onAllNodesWithText("Manage")[0].performClick()
        rule.onNodeWithTag("edit-issuer").performTextReplacement("First Co Renamed")
        rule.onNode(hasContentDescription("Teal")).performClick()
        rule.onNodeWithTag("save-account").performClick()
        rule.waitForText("First Co Renamed")
        val a = state.container.vault.accounts.value.first()
        assertEquals("First Co Renamed", a.issuer)
        assertEquals(5, a.colour)
    }

    @Test fun reorder() {
        rule.waitForText("First Co")
        rule.onAllNodesWithText("Manage")[1].performClick()
        rule.onNodeWithText("Move up").performClick()
        rule.waitUntil(5_000) { issuers() == listOf("Second Co", "First Co") }
    }

    @Test fun deleteNeedsConfirmation() {
        rule.waitForText("First Co")
        rule.onAllNodesWithText("Manage")[0].performClick()
        rule.onNodeWithTag("delete-account").performClick()
        rule.onNodeWithText("Keep it").performClick()
        assertEquals(listOf("First Co", "Second Co"), issuers())
        rule.onNodeWithTag("delete-account").performClick()
        rule.onNodeWithTag("confirm-delete").performClick()
        rule.waitUntil(5_000) { issuers() == listOf("Second Co") }
        rule.waitForText("Accounts")
    }
}
