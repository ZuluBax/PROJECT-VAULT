package app.projectvault.android

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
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
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import app.projectvault.android.vault.VaultBackup
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** Spec §7 end to end through the real screens, with the system file picker stubbed by a local file. */
@RunWith(AndroidJUnit4::class)
class BackupRestoreFlowTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, accounts = listOf("Backup Me Co", "Second Co"))
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    private val backupPassword = "backup only pass phrase"
    private lateinit var file: File

    @Before fun setUp() {
        file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "test-backup.pvbak").apply { delete() }
        Intents.init()
        val result = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(result)
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(result)
    }

    @After fun tearDown() { Intents.release(); file.delete() }

    private fun openBackupScreen() {
        rule.waitForText("Backup Me Co")
        rule.onNodeWithText("Security").performClick()
        rule.onNodeWithTag("open-backup").performClick()
        rule.waitForText("Backup & restore")
    }

    private fun createBackup() {
        rule.onNodeWithTag("backup-password").performTextInput(backupPassword)
        rule.onNodeWithTag("backup-confirm").performTextInput(backupPassword)
        // Use the "save somewhere else" path: it goes through the system picker, which the test stubs with a
        // local file. (The primary "Save backup to this phone" button writes to real Downloads via MediaStore.)
        rule.onNodeWithTag("create-backup-elsewhere").performScrollTo().performClick()
        rule.waitUntil(30_000) {
            rule.onAllNodes(androidx.compose.ui.test.hasText("Backup saved and checked. It's in this phone's storage, called \"test-backup.pvbak\".", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun backupThenRestoreReplacesAccounts() {
        openBackupScreen()
        createBackup()
        assertTrue(VaultBackup.looksLikeBackup(file.readBytes()))
        assertFalse("no plaintext names in the file", String(file.readBytes(), Charsets.ISO_8859_1).contains("Backup Me Co"))
        assertTrue(state.container.preferences.lastBackupAt > 0)

        // Change the vault after the backup was made.
        runBlocking {
            state.container.vault.accounts.value.forEach { state.container.vault.deleteAccount(it.id) }
            state.container.vault.add(ProvisioningData("Added Later", "x", TotpParameters(Base32.decode(TEST_SECRET))))
        }

        rule.onNodeWithTag("choose-backup").performScrollTo().performClick()
        rule.waitForTag("restore-password")
        rule.onNodeWithTag("restore-password").performScrollTo().performTextInput(backupPassword)
        rule.onNodeWithTag("check-backup").performScrollTo().performClick()
        rule.waitForText("This will replace your current 1 account.", 30_000)
        rule.onNodeWithText("• Backup Me Co").assertExists()
        rule.onNodeWithTag("confirm-restore").performScrollTo().performClick()
        rule.waitForText("Restore complete. Your accounts are back.")
        assertEquals(listOf("Backup Me Co", "Second Co"), state.container.vault.accounts.value.map { it.issuer })
    }

    /** Tester bug (2026-12-11): restoring into an empty vault warned "This will replace your current 0 accounts." */
    @Test fun restoringIntoAnEmptyVaultShowsNoReplaceWarning() {
        openBackupScreen()
        createBackup()
        runBlocking { state.container.vault.accounts.value.forEach { state.container.vault.deleteAccount(it.id) } }

        rule.onNodeWithTag("choose-backup").performScrollTo().performClick()
        rule.waitForTag("restore-password")
        rule.onNodeWithTag("restore-password").performScrollTo().performTextInput(backupPassword)
        rule.onNodeWithTag("check-backup").performScrollTo().performClick()
        rule.waitForTag("confirm-restore", 30_000)
        rule.onNodeWithText("This will replace", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Replace my accounts").assertDoesNotExist()
        rule.onNodeWithText("Restore accounts").assertExists()
        rule.onNodeWithTag("confirm-restore").performScrollTo().performClick()
        rule.waitForText("Restore complete. Your accounts are back.")
        assertEquals(listOf("Backup Me Co", "Second Co"), state.container.vault.accounts.value.map { it.issuer })
    }

    @Test fun wrongBackupPasswordChangesNothing() {
        openBackupScreen()
        createBackup()
        rule.onNodeWithTag("choose-backup").performScrollTo().performClick()
        rule.waitForTag("restore-password")
        rule.onNodeWithTag("restore-password").performScrollTo().performTextInput("not the backup password")
        rule.onNodeWithTag("check-backup").performScrollTo().performClick()
        rule.waitForText("The backup password is incorrect, or the file has been changed.", 30_000)
        assertEquals(listOf("Backup Me Co", "Second Co"), state.container.vault.accounts.value.map { it.issuer })
    }

    @Test fun masterPasswordCannotBeTheBackupPassword() {
        openBackupScreen()
        rule.onNodeWithTag("backup-password").performTextInput(TEST_PASSWORD)
        rule.onNodeWithTag("backup-confirm").performTextInput(TEST_PASSWORD)
        rule.onNodeWithTag("create-backup").performClick()
        rule.waitForText("Your backup password must be different from your master password.", 30_000)
    }

    @Test fun nonBackupFileRejected() {
        file.writeText("just some text file")
        openBackupScreen()
        rule.onNodeWithTag("choose-backup").performScrollTo().performClick()
        rule.waitForText("That file isn't a Project Vault backup.")
    }
}
