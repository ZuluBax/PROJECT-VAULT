package app.projectvault.android

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Import through the real screens (file picker stubbed with a test file made by scripts/make_import_fixtures.py). */
@RunWith(AndroidJUnit4::class)
class ImportFlowTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED)
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)
    private lateinit var file: File

    @Before fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation()
        file = File(ctx.targetContext.cacheDir, "aegis-export.json")
        ctx.context.assets.open("import/aegis_encrypted_fast.json").use { input -> file.outputStream().use { input.copyTo(it) } }
        Intents.init()
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))))
    }

    @After fun tearDown() { Intents.release(); file.delete() }

    private fun importOnce() {
        rule.onNodeWithText("Add account").performClick()
        rule.onNodeWithText("Import from another app").performClick()
        rule.onNodeWithTag("choose-import-file").performScrollTo().performClick()
        rule.waitForTag("import-password")
        rule.onNodeWithTag("import-password").performTextInput("not the password")
        rule.onNodeWithTag("import-unlock").performClick()
        rule.waitForText("Incorrect password for this export, or the file was changed.")
        rule.onNodeWithTag("import-password").performTextInput("import test password")
        rule.onNodeWithTag("import-unlock").performClick()
    }

    @Test fun encryptedAegisImportThenDuplicatesSkipped() {
        rule.waitForText("Accounts")
        importOnce()
        rule.waitForText("Ready to import 3 accounts:")
        rule.onNodeWithText("Can't import 3:").assertExists() // HOTP, Steam, 7 digits
        rule.onNodeWithTag("confirm-import").performScrollTo().performClick()
        rule.waitForText("Imported 3 accounts.")
        assertEquals(listOf("Example Bank", "Café 銀行", "Third Co"), state.container.vault.accounts.value.map { it.issuer })

        rule.onNodeWithText("Done").performScrollTo().performClick()
        importOnce()
        rule.waitForText("Nothing new to import.")
        rule.onNodeWithText("Already in Project Vault, skipped: 3").assertExists()
        assertEquals(3, state.container.vault.accounts.value.size)
    }
}

@RunWith(AndroidJUnit4::class)
class SecurityReportUiTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, accounts = listOf("Report Co"))
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    private fun line(word: String, title: String) = rule.onAllNodes(hasContentDescription("$word: $title.", substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun reportReflectsTheRealSetup() {
        rule.waitForText("Report Co")
        rule.onNodeWithText("Security").performClick()
        rule.onNodeWithTag("open-report").performClick()
        rule.waitForTag("report-summary")
        assertTrue("internet", line("Good", "No internet access"))
        assertTrue("android backup", line("Good", "Not in Android cloud backup"))
        assertTrue("screenshots", line("Good", "Screenshot protection"))
        assertTrue("vault", line("Good", "Vault encryption"))
        assertTrue("no backup yet", line("Warning", "Backup"))
        assertTrue("auto-lock", line("Good", "Auto-lock"))
        // Emulators can't pass the hardware check; real phones must.
        val emulator = android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.PRODUCT.startsWith("sdk_gphone") || android.os.Build.HARDWARE.contains("ranchu")
        assertTrue("integrity", line(if (emulator) "Warning" else "Good", "Phone security check"))
        assertTrue(rule.onAllNodes(hasText("checks look good", substring = true)).fetchSemanticsNodes().isNotEmpty())
    }
}
