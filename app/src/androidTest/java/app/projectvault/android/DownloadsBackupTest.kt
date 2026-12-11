package app.projectvault.android

import android.content.ContentUris
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * The primary backup path writes straight into Downloads via MediaStore (no system file picker). This is the
 * route that fixed the silent "does nothing" failure on ColorOS. It must produce a real, readable .pvbak file
 * in the public Downloads folder. Writes to the device's Downloads, so it runs on emulators only (our UI test
 * policy) and removes the file afterwards.
 */
@RunWith(AndroidJUnit4::class)
class DownloadsBackupTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, accounts = listOf("Downloads Co"))
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    private val savedIds = mutableListOf<Long>()

    @After fun cleanUp() {
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        savedIds.forEach { id ->
            runCatching { resolver.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null) }
        }
    }

    @Test fun savingToThisPhoneWritesARealBackupFileInDownloads() {
        rule.waitForText("Downloads Co")
        rule.onNodeWithText("Security").performClick()
        rule.onNodeWithTag("open-backup").performClick()
        rule.waitForText("Backup & restore")

        rule.onNodeWithTag("backup-password").performTextInput("a separate backup pass 2026")
        rule.onNodeWithTag("backup-confirm").performTextInput("a separate backup pass 2026")
        rule.onNodeWithTag("create-backup").performClick() // "Save backup to this phone"
        rule.waitUntil(30_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("export-message")).fetchSemanticsNodes().isNotEmpty() }
        val msg = runCatching {
            rule.onNodeWithTag("export-message").fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(" ") { it.text }
        }.getOrDefault("")
        assertTrue("backup message was: <<$msg>>", msg.contains("Backup saved and checked. It's in your Download folder, called \"project-vault-backup-"))

        // The file really exists in Downloads and is a valid Project Vault backup (magic header), not an empty stub.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        var found = false
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
            "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
            arrayOf("project-vault-backup-%.pvbak"),
            null,
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                savedIds += id
                val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                val bytes = resolver.openInputStream(uri)!!.use { it.readBytes() }
                if (app.projectvault.android.vault.VaultBackup.looksLikeBackup(bytes)) found = true
                assertTrue("no plaintext account name in the backup", !String(bytes, Charsets.ISO_8859_1).contains("Downloads Co"))
            }
        }
        assertTrue("a valid .pvbak backup was written to Downloads", found)
    }
}
