package app.projectvault.android

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.projectvault.android.data.BackupOutcome
import app.projectvault.android.data.LockTimeout
import app.projectvault.android.data.VaultState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Regression: on some phones (seen on ColorOS) the system file picker took the app to the background long
 * enough for the vault to lock, and creating the backup then threw an uncaught exception — the save
 * silently did nothing, with no message. createBackup must now report [BackupOutcome.Locked] instead of
 * throwing, and a screen-off during the deliberate picker window must not lock immediately.
 */
@RunWith(AndroidJUnit4::class)
class BackupLockRaceTest {
    private val state = VaultStateRule(VaultStateRule.Start.UNLOCKED, configure = { it.lockTimeout = LockTimeout.MINUTES_5 })
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(state).around(rule)

    @Test fun createBackupOnALockedVaultReportsLockedInsteadOfCrashing() = runBlocking {
        val vault = state.container.vault
        vault.lock()
        assertTrue(vault.state.value is VaultState.Locked)
        val outcome = vault.createBackup("some backup password 2026")
        assertTrue("locked vault yields Locked, no exception", outcome is BackupOutcome.Locked)
    }

    @Test fun screenOffDuringPickerWindowDoesNotLockImmediately() {
        val vault = state.container.vault
        rule.waitForText("Accounts")
        assertTrue(vault.state.value == VaultState.Unlocked)
        // We are about to open the system picker; a brief screen-off during it must not abandon the backup.
        rule.runOnUiThread {
            vault.expectBackgroundFor(seconds = 60)
            vault.onScreenOff()
        }
        // Give the (wrong) immediate-lock a chance to fire; it must not, because we are inside the grace window.
        Thread.sleep(1_500)
        assertTrue("stays unlocked inside the picker grace window", vault.state.value == VaultState.Unlocked)
    }
}
