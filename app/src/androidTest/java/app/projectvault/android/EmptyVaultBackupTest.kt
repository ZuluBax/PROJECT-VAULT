package app.projectvault.android

import android.provider.MediaStore
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.intent.Intents
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.projectvault.android.data.BackupOutcome
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** A vault with no accounts must not be backed up: there is nothing in it, and an "empty" backup is misleading. */
@RunWith(AndroidJUnit4::class)
class EmptyVaultBackupTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED) // no accounts
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Before fun setUp() { Intents.init() }
    @After fun tearDown() { Intents.release() }

    private fun backupFilesInDownloads(): Int {
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        return resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?", arrayOf("project-vault-backup-%.pvbak"), null,
        )?.use { it.count } ?: 0
    }

    @Test fun createBackupRefusesAnEmptyVault() = runBlocking {
        assertTrue(state.container.vault.createBackup("a separate backup pass 2026") is BackupOutcome.Empty)
    }

    @Test fun bothButtonsStopWithAMessageAndWriteNothing() {
        val before = backupFilesInDownloads()
        rule.waitForText("Accounts")
        rule.onNodeWithText("Security").performClick()
        rule.onNodeWithTag("open-backup").performClick()
        rule.waitForText("Backup & restore")
        rule.onNodeWithTag("backup-password").performTextInput("a separate backup pass 2026")
        rule.onNodeWithTag("backup-confirm").performTextInput("a separate backup pass 2026")

        rule.onNodeWithTag("create-backup").performClick()
        rule.waitForText(EMPTY_MESSAGE, 10_000)

        rule.onNodeWithTag("create-backup-elsewhere").performScrollTo().performClick()
        rule.waitForText(EMPTY_MESSAGE, 10_000)

        assertTrue("picker never opened", Intents.getIntents().none { it.action == android.content.Intent.ACTION_CREATE_DOCUMENT })
        assertEquals("no backup file written", before, backupFilesInDownloads())
    }

    private companion object {
        const val EMPTY_MESSAGE = "There's nothing to back up yet. Add an account first."
    }
}
