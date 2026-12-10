package app.projectvault.android

import android.os.Debug
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.totp.Base32
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Pentest regression (2026-12-10): while a code is revealed, the app must not pile up a fresh copy of the
 * TOTP secret every second. A code only changes once per period, so it must be generated once per period,
 * not once per UI tick. The test dumps its OWN process heap (no root needed) and counts copies of the
 * raw secret after holding a revealed code for several ticks.
 */
@RunWith(AndroidJUnit4::class)
class MemoryFootprintTest {
    private val secret = Base32.decode("JBSWY3DPEHPK3PXP") // the raw bytes an attacker would hunt for
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, accounts = listOf("Footprint Co"))
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun revealedCodeDoesNotAccumulateSecretCopiesPerSecond() {
        rule.waitForText("Footprint Co")
        rule.onAllNodesWithText("Show code")[0].performClick()
        rule.waitForText("Copy", 5_000)
        Thread.sleep(12_000) // 12 one-second ticks: the old code made ~12 un-wiped SecretKeySpec copies
        rule.waitForIdle()

        val file = File(rule.activity.cacheDir, "footprint.hprof")
        Runtime.getRuntime().gc()
        Debug.dumpHprofData(file.absolutePath)
        val heap = file.readBytes()
        file.delete()

        var copies = 0
        var i = heap.indexOf(secret)
        while (i >= 0) { copies++; i = heap.indexOf(secret, i + 1) }
        // Necessary copies while unlocked: the live secret + at most one or two in-flight generation buffers.
        // Per-second generation would give ~12+. A small bound proves generation is once-per-period.
        // With once-per-step generation the footprint stays small no matter how long the code is shown.
        assertTrue("secret copied $copies times after 12s revealed (expected a small, bounded number)", copies in 1..5)
    }
}

private fun ByteArray.indexOf(needle: ByteArray, from: Int = 0): Int {
    outer@ for (i in from..(size - needle.size)) {
        for (j in needle.indices) if (this[i + j] != needle[j]) continue@outer
        return i
    }
    return -1
}
