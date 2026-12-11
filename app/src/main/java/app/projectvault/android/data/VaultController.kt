package app.projectvault.android.data

import app.projectvault.android.keystore.BiometricKeys
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.vault.Account
import app.projectvault.android.vault.BackupContents
import app.projectvault.android.vault.BackupPasswordSameAsMasterException
import app.projectvault.android.vault.NotABackupException
import app.projectvault.android.vault.VaultBackup
import app.projectvault.android.vault.BiometricSlotFailedException
import app.projectvault.android.vault.EncryptedKey
import app.projectvault.android.vault.NotEnoughMemoryException
import app.projectvault.android.vault.PasswordPolicyException
import app.projectvault.android.vault.UnsupportedVaultVersionException
import app.projectvault.android.vault.VaultCorruptedException
import app.projectvault.android.vault.VaultManager
import app.projectvault.android.vault.WeakPasswordException
import app.projectvault.android.vault.VaultSession
import app.projectvault.android.vault.WrongPasswordException
import javax.crypto.Cipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface VaultState {
    data object NoVault : VaultState
    /** [biometricEnabled]: the vault has a biometric slot. [biometricWasReset]: it was found invalid and needs the password. */
    data class Locked(val biometricEnabled: Boolean, val biometricWasReset: Boolean = false) : VaultState
    data object Unlocked : VaultState
}

/** Result of anything that checks the master password. Messages for the user live in the UI. */
sealed interface AuthOutcome {
    data object Success : AuthOutcome
    data object WrongPassword : AuthOutcome
    data class Throttled(val seconds: Long) : AuthOutcome
    data class PasswordRejected(val reason: PasswordPolicyException.Reason) : AuthOutcome
    data class WeakPassword(val reasons: List<String>) : AuthOutcome
    data object Damaged : AuthOutcome
    data object NewerVersion : AuthOutcome
    data object OutOfMemory : AuthOutcome
    data object BiometricUnavailable : AuthOutcome
    /** The vault was erased after too many wrong passwords (opt-in). */
    data object Wiped : AuthOutcome
}

sealed interface BackupOutcome {
    class Created(val bytes: ByteArray) : BackupOutcome
    data object SameAsMaster : BackupOutcome
    data class Rejected(val reason: PasswordPolicyException.Reason) : BackupOutcome
    data class Weak(val reasons: List<String>) : BackupOutcome
    data object OutOfMemory : BackupOutcome

    /** The vault locked (e.g. screen off, or the file picker was open too long) before the backup was made. */
    data object Locked : BackupOutcome

    /** The vault has no accounts, so there is nothing to back up. */
    data object Empty : BackupOutcome
}

/** What the restore screen may show: names and counts only, never secrets. */
sealed interface RestoreCheck {
    class Ready(val createdAtEpochSeconds: Long, val names: List<String>, val currentCount: Int) : RestoreCheck
    data object NotABackup : RestoreCheck
    data object WrongPassword : RestoreCheck
    data object Damaged : RestoreCheck
    data object NewerVersion : RestoreCheck
    data object OutOfMemory : RestoreCheck
}

sealed interface BiometricStart {
    class Ready(val cipher: Cipher) : BiometricStart
    data object NotSetUp : BiometricStart
    /** The Keystore key is gone (new fingerprint, screen lock removed): use the password; slot removed after. */
    data object WasReset : BiometricStart
}

/**
 * The one place that holds the unlocked vault. UI code never sees keys: it asks this class to
 * unlock, lock, add and so on. Slow work (Argon2id, disk) runs off the main thread, and operations
 * are serialised with a mutex so two can never interleave.
 */
class VaultController(
    private val manager: VaultManager,
    private val keys: BiometricKeys,
    private val throttle: UnlockThrottle,
    private val prefs: AppPreferences,
    private val appScope: CoroutineScope,
) : AccountRepository {

    private val mutex = Mutex()
    @Volatile private var session: VaultSession? = null
    private var biometricWasReset = false
    private var pendingLock: Job? = null
    /** A decrypted backup waiting for the user to confirm. Wiped on cancel, confirm or lock. */
    private var pendingRestore: BackupContents? = null
    /** Until when (elapsed ms) going to the background is expected, e.g. the system file picker. */
    private var backgroundGraceUntil = 0L

    private val _state = MutableStateFlow(lockedState())
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    override val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    /** Set when a password unlock found (and removed) a dead biometric slot, so the UI can explain. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()
    fun clearNotice() { _notice.value = null }

    private fun lockedState(): VaultState {
        if (!manager.exists()) return VaultState.NoVault
        val hasSlot = runCatching { manager.biometricSlot() != null }.getOrDefault(false)
        return VaultState.Locked(biometricEnabled = hasSlot && !biometricWasReset, biometricWasReset = biometricWasReset)
    }

    /** Re-reads whether a vault exists (used after tests or external changes while locked). */
    fun refresh() { if (session == null) _state.value = lockedState() }

    // ---- create / unlock / lock ---------------------------------------------------------------

    suspend fun create(password: CharSequence): AuthOutcome = critical {
        withContext(Dispatchers.Default) {
            try {
                open(manager.create(password))
                AuthOutcome.Success
            } catch (e: PasswordPolicyException) {
                AuthOutcome.PasswordRejected(e.reason)
            } catch (e: WeakPasswordException) {
                AuthOutcome.WeakPassword(e.reasons)
            } catch (_: NotEnoughMemoryException) {
                AuthOutcome.OutOfMemory
            }
        }
    }

    suspend fun unlockWithPassword(password: CharSequence): AuthOutcome = critical {
        val outcome = guarded { manager.unlock(password) }
        when {
            outcome == AuthOutcome.Success -> { removeDeadBiometricSlot(); outcome }
            // A wrong password was recorded. If the opt-in wipe threshold is reached, erase the vault.
            (outcome is AuthOutcome.WrongPassword || outcome is AuthOutcome.Throttled) && wipeThresholdReached() -> {
                wipeVault(); AuthOutcome.Wiped
            }
            else -> outcome
        }
    }

    private fun wipeThresholdReached(): Boolean {
        val threshold = prefs.wipeAfterFailures
        return threshold > 0 && throttle.failureCount() >= threshold
    }

    /** Erases the vault and the biometric key after too many wrong passwords (opt-in, Feature 3). */
    private fun wipeVault() {
        session?.close(); session = null
        manager.deleteVault()
        runCatching { keys.deleteKey() }.getOrNull()
        throttle.recordSuccess() // reset the counter; there is nothing left to guess
        biometricWasReset = false
        _accounts.value = emptyList()
        _state.value = VaultState.NoVault
    }

    fun startBiometricUnlock(): BiometricStart {
        val slot = runCatching { manager.biometricSlot() }.getOrNull() ?: return BiometricStart.NotSetUp
        if (biometricWasReset) return BiometricStart.WasReset
        return when (val c = keys.cipherForDecryption(slot.iv)) {
            is BiometricKeys.CipherResult.Ready -> BiometricStart.Ready(c.cipher)
            BiometricKeys.CipherResult.Invalidated, BiometricKeys.CipherResult.Missing -> {
                keys.deleteKey()
                biometricWasReset = true
                _state.value = lockedState()
                BiometricStart.WasReset
            }
        }
    }

    /** [cipher] must come from [startBiometricUnlock] and have been authorised by BiometricPrompt. */
    suspend fun unlockWithBiometric(cipher: Cipher): AuthOutcome = critical {
        withContext(Dispatchers.Default) {
            try {
                open(manager.unlockWithBiometric { ciphertext, aad -> cipher.updateAAD(aad); cipher.doFinal(ciphertext) })
                throttle.recordSuccess()
                AuthOutcome.Success
            } catch (_: BiometricSlotFailedException) {
                // If the key died while the prompt was open, handle it exactly like a detected reset.
                val slot = runCatching { manager.biometricSlot() }.getOrNull()
                if (slot == null || keys.cipherForDecryption(slot.iv) !is BiometricKeys.CipherResult.Ready) {
                    keys.deleteKey()
                    biometricWasReset = true
                    _state.value = lockedState()
                }
                AuthOutcome.BiometricUnavailable
            } catch (_: VaultCorruptedException) {
                AuthOutcome.Damaged
            } catch (_: UnsupportedVaultVersionException) {
                AuthOutcome.NewerVersion
            }
        }
    }

    fun lock() {
        backgroundGraceUntil = 0 // once locked, any "expected background" window is moot
        pendingLock?.cancel()
        pendingRestore?.close()
        pendingRestore = null
        session?.close() // wipes the vault key and every account secret
        session = null
        _accounts.value = emptyList()
        _state.value = lockedState()
    }

    /** App went to the background (spec §2.3; default: lock immediately). */
    fun onAppBackground() {
        if (session == null) return
        val grace = backgroundGraceUntil - android.os.SystemClock.elapsedRealtime()
        if (grace > 0) {
            // We sent the user to the system file picker ourselves: don't lock straight away, but
            // never stay unlocked in the background for longer than the grace period.
            pendingLock?.cancel()
            pendingLock = appScope.launch { delay(grace); lock() }
            return
        }
        val timeout = prefs.lockTimeout
        if (timeout == LockTimeout.IMMEDIATE) {
            lock()
        } else {
            pendingLock?.cancel()
            pendingLock = appScope.launch { delay(timeout.seconds * 1000L); lock() }
        }
    }

    fun onAppForeground() { pendingLock?.cancel() }

    /**
     * The screen turned off. Normally lock immediately (ignores the auto-lock timeout): a strong "away"
     * signal. The one exception is the short window after [expectBackgroundFor]: we deliberately sent the
     * user to the system file picker, and some phones (e.g. ColorOS opening Google Drive) briefly turn the
     * screen off as part of that. Locking then would silently abandon the backup. We still never stay
     * unlocked past the grace window.
     */
    fun onScreenOff() {
        if (session == null) return
        val grace = backgroundGraceUntil - android.os.SystemClock.elapsedRealtime()
        if (grace > 0) {
            pendingLock?.cancel()
            pendingLock = appScope.launch { delay(grace); lock() }
        } else {
            lock()
        }
    }

    /** Call just before opening the system file picker (backup/restore). One use, at most [seconds]. */
    fun expectBackgroundFor(seconds: Int = 300) {
        backgroundGraceUntil = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
    }

    fun endExpectedBackground() { backgroundGraceUntil = 0 }

    // ---- backup / restore (spec §7) ------------------------------------------------------------

    suspend fun createBackup(backupPassword: CharSequence): BackupOutcome = critical {
        if (session == null) return@critical BackupOutcome.Locked
        if (requireSession().accounts.isEmpty()) return@critical BackupOutcome.Empty
        withContext(Dispatchers.Default) {
            try {
                BackupOutcome.Created(requireSession().exportBackup(backupPassword))
            } catch (_: IllegalStateException) {
                // The vault locked between the check above and here (e.g. screen off mid-encrypt).
                BackupOutcome.Locked
            } catch (_: BackupPasswordSameAsMasterException) {
                BackupOutcome.SameAsMaster
            } catch (e: PasswordPolicyException) {
                BackupOutcome.Rejected(e.reason)
            } catch (e: WeakPasswordException) {
                BackupOutcome.Weak(e.reasons)
            } catch (_: NotEnoughMemoryException) {
                BackupOutcome.OutOfMemory
            }
        }
    }

    /** Re-reads a just-written file and decrypts it, so "saved" really means "can be restored". */
    suspend fun verifyBackup(bytes: ByteArray, backupPassword: CharSequence): Boolean = withContext(Dispatchers.Default) {
        runCatching { VaultBackup.read(bytes, backupPassword).close() }.isSuccess
    }

    fun markBackedUp() { prefs.lastBackupAt = System.currentTimeMillis() / 1000 }

    /** Step 1 of restore: decrypt in memory and validate. Nothing changes until [confirmRestore]. */
    suspend fun checkBackup(bytes: ByteArray, backupPassword: CharSequence): RestoreCheck = critical {
        val current = requireSession().accounts.size
        withContext(Dispatchers.Default) {
            pendingRestore?.close()
            pendingRestore = null
            try {
                val contents = VaultBackup.read(bytes, backupPassword)
                pendingRestore = contents
                RestoreCheck.Ready(contents.createdAtEpochSeconds, contents.accounts.map { it.displayTitle }, current)
            } catch (_: NotABackupException) {
                RestoreCheck.NotABackup
            } catch (_: WrongPasswordException) {
                RestoreCheck.WrongPassword
            } catch (_: VaultCorruptedException) {
                RestoreCheck.Damaged
            } catch (_: UnsupportedVaultVersionException) {
                RestoreCheck.NewerVersion
            } catch (_: NotEnoughMemoryException) {
                RestoreCheck.OutOfMemory
            }
        }
    }

    /** Step 2: replace the accounts. A failure leaves the current vault exactly as it was. */
    suspend fun confirmRestore(): Boolean = critical {
        val contents = pendingRestore ?: return@critical false
        withContext(Dispatchers.IO) {
            try {
                val s = requireSession()
                s.restore(contents)
                _accounts.value = s.accounts
                true
            } catch (e: Exception) {
                false
            } finally {
                contents.close()
                pendingRestore = null
            }
        }
    }

    fun cancelRestore() {
        pendingRestore?.close()
        pendingRestore = null
    }

    // ---- unlocked-only operations ------------------------------------------------------------

    override suspend fun add(data: ProvisioningData): Account = critical {
        withContext(Dispatchers.IO) {
            val s = requireSession()
            s.add(data).also { _accounts.value = s.accounts }
        }
    }

    suspend fun updateAccount(id: String, issuer: String, accountName: String, colour: Int): Boolean = critical {
        withContext(Dispatchers.IO) { val s = requireSession(); s.update(id, issuer, accountName, colour).also { _accounts.value = s.accounts } }
    }

    suspend fun moveAccount(id: String, toIndex: Int): Boolean = critical {
        withContext(Dispatchers.IO) { val s = requireSession(); s.move(id, toIndex).also { _accounts.value = s.accounts } }
    }

    suspend fun deleteAccount(id: String): Boolean = critical {
        withContext(Dispatchers.IO) { val s = requireSession(); s.remove(id).also { _accounts.value = s.accounts } }
    }

    /** Splits an import into new accounts and ones already in the vault (same names and same secret/settings). */
    fun splitDuplicates(candidates: List<ProvisioningData>): Pair<List<ProvisioningData>, List<ProvisioningData>> {
        val existing = _accounts.value
        return candidates.partition { c ->
            existing.none { a -> a.issuer == c.issuer && a.accountName == c.accountName && a.totp == c.parameters }
        }
    }

    /** Adds imported accounts in one verified save (all or nothing). Returns how many were added. */
    suspend fun importAccounts(items: List<ProvisioningData>): Int = critical {
        withContext(Dispatchers.IO) {
            val s = requireSession()
            s.addAll(items).size.also { _accounts.value = s.accounts }
        }
    }

    suspend fun verifyPassword(password: CharSequence): AuthOutcome = critical {
        val s = requireSession()
        guarded { s.verifyPassword(password); null }
    }

    suspend fun changePassword(current: CharSequence, new: CharSequence): AuthOutcome = critical {
        val s = requireSession()
        guarded { s.changePassword(current, new); null }
    }

    /** Step 1 of turning biometrics on: a fresh Keystore key and a cipher for BiometricPrompt. */
    fun startBiometricEnrolment(): Cipher? {
        keys.createKey()
        return (keys.cipherForEncryption() as? BiometricKeys.CipherResult.Ready)?.cipher
    }

    /** Step 2: [cipher] was authorised by BiometricPrompt. Stores the biometric copy of the vault key. */
    suspend fun finishBiometricEnrolment(cipher: Cipher): Boolean = critical {
        withContext(Dispatchers.IO) {
            try {
                requireSession().enableBiometric(keys.alias) { plaintext, aad ->
                    cipher.updateAAD(aad)
                    val ciphertext = cipher.doFinal(plaintext)
                    EncryptedKey(cipher.iv, ciphertext)
                }
                biometricWasReset = false
                true
            } catch (e: java.security.GeneralSecurityException) {
                keys.deleteKey()
                false
            }
        }
    }

    suspend fun disableBiometric() = critical {
        withContext(Dispatchers.IO) {
            requireSession().disableBiometric()
            keys.deleteKey()
        }
    }

    val biometricEnabled: Boolean get() = session?.hasBiometric == true

    val passwordProtection get() = session?.passwordProtection
    val wipeAfterFailures: Int get() = prefs.wipeAfterFailures
    val failedAttempts: Int get() = throttle.failureCount()
    /** Seconds left before another password may be tried (0 = now). Stored on disk, so it survives a restart. */
    fun secondsToWait(): Long = throttle.secondsToWait()

    fun biometricKeyDescription(): BiometricKeys.KeyDescription? = runCatching { keys.describeKey() }.getOrNull()

    // ---- helpers ---------------------------------------------------------------------------

    /**
     * Every vault operation goes through here: one at a time (mutex), and NonCancellable, so once
     * started it always finishes. Callers run in screen scopes that are cancelled when the screen
     * changes (e.g. unlocking swaps the unlock screen out). Without this, the follow-up step of an
     * unlock (removing a dead biometric slot) was abandoned about half the time.
     */
    private suspend fun <T> critical(block: suspend () -> T): T = mutex.withLock { withContext(NonCancellable) { block() } }

    private fun open(s: VaultSession) {
        session?.close()
        session = s
        _accounts.value = s.accounts
        _state.value = VaultState.Unlocked
    }

    private fun requireSession(): VaultSession = session ?: throw IllegalStateException("vault is locked")

    /** Spec §3.2: a dead biometric slot is removed after a password unlock. The password slot is never touched. */
    private suspend fun removeDeadBiometricSlot() = withContext(Dispatchers.IO) {
        val s = session ?: return@withContext
        if (s.hasBiometric && (biometricWasReset || !keys.hasKey())) {
            s.disableBiometric()
            keys.deleteKey()
            _notice.value = "Fingerprint unlock was turned off because your phone's fingerprints or screen lock changed. You can turn it on again on the Security screen."
        }
        biometricWasReset = false
    }

    /**
     * Runs a password check with throttling (threat model R3). [action] returns a new session to open,
     * or null when it only checks a password inside the current session.
     */
    private suspend fun guarded(action: () -> VaultSession?): AuthOutcome {
        val wait = throttle.secondsToWait()
        if (wait > 0) return AuthOutcome.Throttled(wait)
        return withContext(Dispatchers.Default) {
            try {
                action()?.let { open(it) }
                throttle.recordSuccess()
                AuthOutcome.Success
            } catch (_: WrongPasswordException) {
                throttle.recordFailure()
                val next = throttle.secondsToWait()
                if (next > 0) AuthOutcome.Throttled(next) else AuthOutcome.WrongPassword
            } catch (e: PasswordPolicyException) {
                AuthOutcome.PasswordRejected(e.reason)
            } catch (e: WeakPasswordException) {
                AuthOutcome.WeakPassword(e.reasons)
            } catch (_: VaultCorruptedException) {
                AuthOutcome.Damaged
            } catch (_: UnsupportedVaultVersionException) {
                AuthOutcome.NewerVersion
            } catch (_: NotEnoughMemoryException) {
                AuthOutcome.OutOfMemory
            }
        }
    }
}
