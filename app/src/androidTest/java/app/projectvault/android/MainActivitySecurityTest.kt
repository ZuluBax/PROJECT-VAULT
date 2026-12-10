package app.projectvault.android

import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivitySecurityTest {

    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(VaultStateRule(VaultStateRule.Start.NO_VAULT)).around(compose)
    private val rule get() = compose

    /** Threat model R8: screenshots, screen recording and recent-apps previews must be blocked. */
    @Test
    fun windowHasFlagSecure() {
        rule.activityRule.scenario.onActivity { activity ->
            assertEquals(FLAG_SECURE, activity.window.attributes.flags and FLAG_SECURE)
        }
    }

    @Test
    fun newInstallStartsOnWelcomeScreen() {
        rule.onNodeWithText("Welcome").assertIsDisplayed()
    }
}
