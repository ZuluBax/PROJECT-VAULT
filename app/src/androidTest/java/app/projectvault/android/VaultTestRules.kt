package app.projectvault.android

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.core.app.ApplicationProvider
import app.projectvault.android.data.AppPreferences
import app.projectvault.android.data.AuthOutcome
import app.projectvault.android.keystore.BiometricKeys
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.rules.ExternalResource

const val TEST_PASSWORD = "instrumented test pass phrase"
const val TEST_SECRET = "JBSWY3DPEHPK3PXP" // public example key, not a real account

/**
 * Puts the app in a known state BEFORE the activity starts: no vault, a locked vault, or an unlocked one.
 * WARNING: this deletes the debug app's vault on the device it runs on. Never run tests against real accounts.
 */
class VaultStateRule(
    private val start: Start,
    /** Accounts to add (by service name) before the app starts. Needs UNLOCKED. */
    private val accounts: List<String> = emptyList(),
    /** Settings to apply before the app starts. */
    private val configure: (AppPreferences) -> Unit = {},
) : ExternalResource() {
    enum class Start { NO_VAULT, LOCKED, UNLOCKED }

    val container: AppContainer get() = ApplicationProvider.getApplicationContext<ProjectVaultApplication>().container

    override fun before() {
        val app = ApplicationProvider.getApplicationContext<ProjectVaultApplication>()
        container.vault.lock()
        container.vaultDirectory.deleteRecursively()
        app.getSharedPreferences(AppPreferences.FILE_NAME, 0).edit().clear().commit()
        BiometricKeys().deleteKey()
        container.vault.refresh()
        if (start != Start.NO_VAULT) {
            assertEquals(AuthOutcome.Success, runBlocking { container.vault.create(TEST_PASSWORD) })
            runBlocking {
                accounts.forEach { container.vault.add(ProvisioningData(it, "user@example.com", TotpParameters(Base32.decode(TEST_SECRET)))) }
            }
            if (start == Start.LOCKED) container.vault.lock()
        }
        configure(container.preferences)
    }
}

/** Waits for slow work (Argon2id takes about a second per password check on a phone). */
fun ComposeTestRule.waitForText(text: String, timeoutMs: Long = 20_000) =
    waitUntil(timeoutMs) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

fun ComposeTestRule.waitForTag(tag: String, timeoutMs: Long = 20_000) =
    waitUntil(timeoutMs) { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
