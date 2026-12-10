package app.projectvault.android.data

import app.projectvault.android.keystore.BiometricKeys
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.vault.Account
import app.projectvault.android.vault.BiometricSlotFailedException
import app.projectvault.android.vault.EncryptedKey
import app.projectvault.android.vault.NotEnoughMemoryException
import app.projectvault.android.vault.PasswordPolicyException
import app.projectvault.android.vault.UnsupportedVaultVersionException
import app.projectvault.android.vault.VaultCorruptedException
import app.projectvault.android.vault.VaultManager
import app.projectvault.android.vault.VaultSession
import app.projectvault.android.vault.WrongPasswordException
import javax.crypto.Cipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    data object Damaged : AuthOutcome
    data object NewerVersion : AuthOutcome
    data object OutOfMemory : AuthOutcome
    data object BiometricUnavailable : AuthOutcome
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

    suspend fun create(password: CharSequence): AuthOutcome = mutex.withLock {
        withContext(Dispatchers.Default) {
            try {
                open(manager.create(password))
                AuthOutcome.Success
            } catch (e: PasswordPolicyException) {
                AuthOutcome.PasswordRejected(e.reason)
            } catch (_: NotEnoughMemoryException) {
                AuthOutcome.OutOfMemory
            }
        }
    }

    suspend fun unlockWithPassword(password: CharSequence): AuthOutcome = mutex.withLock {
        guarded { manager.unlock(password) }.also { outcome ->
            if (outcome == AuthOutcome.Success) removeDeadBiometricSlot()
        }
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
    suspend fun unlockWithBiometric(cipher: Cipher): AuthOutcome = mutex.withLock {
        withContext(Dispatchers.Default) {
            try {
                open(manager.unlockWithBiometric { ciphertext, aad -> cipher.updateAAD(aad); cipher.doFinal(ciphertext) })
                throttle.recordSuccess()
                AuthOutcome.Success
            } catch (_: BiometricSlotFailedException) {
                AuthOutcome.BiometricUnavailable
            } catch (_: VaultCorruptedException) {
                AuthOutcome.Damaged
            } catch (_: UnsupportedVaultVersionException) {
                AuthOutcome.NewerVersion
            }
        }
    }

    fun lock() {
        pendingLock?.cancel()
        session?.close() // wipes the vault key and every account secret
        session = null
        _accounts.value = emptyList()
        _state.value = lockedState()
    }

    /** App went to the background (spec §2.3; default: lock immediately). */
    fun onAppBackground() {
        if (session == null) return
        val timeout = prefs.lockTimeout
        if (timeout == LockTimeout.IMMEDIATE) {
            lock()
        } else {
            pendingLock?.cancel()
            pendingLock = appScope.launch { delay(timeout.seconds * 1000L); lock() }
        }
    }

    fun onAppForeground() { pendingLock?.cancel() }

    // ---- unlocked-only operations ------------------------------------------------------------

    override suspend fun add(data: ProvisioningData): Account = mutex.withLock {
        withContext(Dispatchers.IO) {
            val s = requireSession()
            s.add(data).also { _accounts.value = s.accounts }
        }
    }

    suspend fun updateAccount(id: String, issuer: String, accountName: String, colour: Int): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) { val s = requireSession(); s.update(id, issuer, accountName, colour).also { _accounts.value = s.accounts } }
    }

    suspend fun moveAccount(id: String, toIndex: Int): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) { val s = requireSession(); s.move(id, toIndex).also { _accounts.value = s.accounts } }
    }

    suspend fun deleteAccount(id: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) { val s = requireSession(); s.remove(id).also { _accounts.value = s.accounts } }
    }

    suspend fun verifyPassword(password: CharSequence): AuthOutcome = mutex.withLock {
        val s = requireSession()
        guarded { s.verifyPassword(password); null }
    }

    suspend fun changePassword(current: CharSequence, new: CharSequence): AuthOutcome = mutex.withLock {
        val s = requireSession()
        guarded { s.changePassword(current, new); null }
    }

    /** Step 1 of turning biometrics on: a fresh Keystore key and a cipher for BiometricPrompt. */
    fun startBiometricEnrolment(): Cipher? {
        keys.createKey()
        return (keys.cipherForEncryption() as? BiometricKeys.CipherResult.Ready)?.cipher
    }

    /** Step 2: [cipher] was authorised by BiometricPrompt. Stores the biometric copy of the vault key. */
    suspend fun finishBiometricEnrolment(cipher: Cipher): Boolean = mutex.withLock {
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

    suspend fun disableBiometric() = mutex.withLock {
        withContext(Dispatchers.IO) {
            requireSession().disableBiometric()
            keys.deleteKey()
        }
    }

    val biometricEnabled: Boolean get() = session?.hasBiometric == true

    fun biometricKeyDescription(): BiometricKeys.KeyDescription? = runCatching { keys.describeKey() }.getOrNull()

    // ---- helpers ---------------------------------------------------------------------------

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
            _notice.value = "Fingerprint unlock was turned off because your phone's fingerprints or screen lock changed. You can turn it on again in Security."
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
