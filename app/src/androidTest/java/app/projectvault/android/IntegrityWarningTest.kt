package app.projectvault.android

import android.os.Build
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.keystore.IntegrityVerdict
import app.projectvault.android.security.IntegrityGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Debug builds never block (the release build does: see scripts/e2e-release-blocked-emulator.sh). */
@RunWith(AndroidJUnit4::class)
class IntegrityWarningTest {
    private val state = VaultStateRule(VaultStateRule.Start.NO_VAULT)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    private fun isEmulator() = Build.FINGERPRINT.contains("generic") || Build.PRODUCT.startsWith("sdk_gphone") || Build.HARDWARE.contains("ranchu")

    @Test fun debugBuildWarnsButDoesNotBlock() {
        assertFalse("debug builds must not enforce", state.container.integrity.enforce)
        rule.waitUntil(15_000) { state.container.integrity.state.value is IntegrityGate.State.Done }
        val verdict = (state.container.integrity.state.value as IntegrityGate.State.Done).verdict
        rule.waitForText("Welcome") // the app still opens
        val warned = rule.onAllNodes(hasTestTag("integrity-warning")).fetchSemanticsNodes().isNotEmpty()
        if (isEmulator()) {
            assertTrue("emulator must fail the check", verdict is IntegrityVerdict.Untrusted)
            assertTrue("warning banner shown", warned)
        } else {
            assertTrue("a stock locked phone must pass, got $verdict", verdict is IntegrityVerdict.Trusted)
            assertFalse("no banner on a trusted phone", warned)
        }
    }
}
