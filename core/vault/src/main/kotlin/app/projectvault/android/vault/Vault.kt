package app.projectvault.android.vault

import app.projectvault.android.crypto.AesGcm
import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.crypto.Argon2id
import app.projectvault.android.crypto.AuthenticationFailedException
import app.projectvault.android.crypto.CryptoRandom
import app.projectvault.android.crypto.KdfOutOfMemoryException
import app.projectvault.android.crypto.KdfParametersRejectedException
import app.projectvault.android.crypto.PasswordEncoding
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.TotpParameters
import java.security.MessageDigest
import java.util.UUID

/** Creates and opens the vault (envelope encryption, ADR 0001). One instance per app. */
class VaultManager(private val store: VaultStore, private val kdfParams: Argon2Params = Argon2Params.DEFAULT) {

    fun exists(): Boolean = store.exists()

    fun create(password: CharSequence): VaultSession {
        if (store.exists()) throw VaultAlreadyExistsException()
        PasswordPolicy.check(password)
        store.discardLeftovers()
        val dek = CryptoRandom.bytes(AesGcm.KEY_LENGTH)
        val vaultId = CryptoRandom.bytes(VaultFormat.VAULT_ID_LENGTH)
        try {
            val slot = PasswordSlots.create(dek, password, kdfParams, vaultId)
            val session = VaultSession(store, kdfParams, vaultId, slot, null, dek.copyOf(), mutableListOf())
            session.save(session.accountsInternal, slot, checkPassword = password)
            return session
        } finally {
            dek.fill(0)
        }
    }

    fun unlock(password: CharSequence): VaultSession {
        if (!store.exists()) throw NoVaultException()
        store.discardLeftovers()
        val file = VaultFormat.decode(store.read())
        val dek = PasswordSlots.unwrap(file.passwordSlot, password, file.vaultId)
        val plaintext = try {
            AesGcm.open(dek, file.body.nonce, file.body.ciphertext, VaultFormat.bodyAad(file.vaultId))
        } catch (_: AuthenticationFailedException) {
            dek.fill(0)
            throw VaultCorruptedException("body failed authentication")
        }
        try {
            val accounts = VaultBody.decode(plaintext)
            return VaultSession(store, kdfParams, file.vaultId, file.passwordSlot, file.biometricSlot, dek, accounts.toMutableList())
        } catch (e: VaultException) {
            dek.fill(0)
            throw e
        } finally {
            plaintext.fill(0)
        }
    }
}

/** Password slot = DEK wrapped with an Argon2id-derived key (ARCHITECTURE.md §3.3). */
internal object PasswordSlots {
    fun create(dek: ByteArray, password: CharSequence, params: Argon2Params, vaultId: ByteArray): PasswordSlot {
        val salt = CryptoRandom.bytes(Argon2id.SALT_LENGTH)
        val kek = derive(password, salt, params)
        try {
            return PasswordSlot(params, salt, AesGcm.seal(kek, dek, VaultFormat.passwordSlotAad(vaultId)))
        } finally {
            kek.fill(0)
        }
    }

    fun unwrap(slot: PasswordSlot, password: CharSequence, vaultId: ByteArray): ByteArray {
        val kek = derive(password, slot.salt, slot.params)
        try {
            return AesGcm.open(kek, slot.wrappedDek.nonce, slot.wrappedDek.ciphertext, VaultFormat.passwordSlotAad(vaultId))
        } catch (_: AuthenticationFailedException) {
            throw WrongPasswordException()
        } finally {
            kek.fill(0)
        }
    }

    private fun derive(password: CharSequence, salt: ByteArray, params: Argon2Params): ByteArray {
        val bytes = PasswordEncoding.toBytes(password)
        try {
            return Argon2id.deriveKey(bytes, salt, params)
        } catch (_: KdfParametersRejectedException) {
            throw VaultCorruptedException("key derivation settings out of range")
        } catch (_: KdfOutOfMemoryException) {
            throw NotEnoughMemoryException()
        } finally {
            bytes.fill(0)
        }
    }
}

/**
 * An unlocked vault. Holds the vault key (DEK) and decrypted accounts in memory only.
 * Every change is written to disk (and checked) before it shows up here, so memory and disk never
 * disagree. [close] wipes the key and the account secrets (spec §2.3).
 */
class VaultSession internal constructor(
    private val store: VaultStore,
    /** The app's current Argon2 settings: always used for NEW slots, so weaker old settings get upgraded. */
    private val kdfParams: Argon2Params,
    private val vaultId: ByteArray,
    private var passwordSlot: PasswordSlot,
    private val biometricSlot: BiometricSlot?,
    private val dek: ByteArray,
    internal val accountsInternal: MutableList<Account>,
) : AutoCloseable {

    @Volatile var isClosed: Boolean = false
        private set

    val accounts: List<Account>
        @Synchronized get() { checkOpen(); return accountsInternal.toList() }

    @Synchronized
    fun add(data: ProvisioningData): Account {
        checkOpen()
        val p = data.parameters
        val secret = p.secretCopy()
        val account = try {
            Account(UUID.randomUUID().toString(), data.issuer, data.accountName, TotpParameters(secret, p.algorithm, p.digits, p.periodSeconds))
        } finally {
            secret.fill(0)
        }
        save(accountsInternal + account, passwordSlot)
        accountsInternal += account
        return account
    }

    /** Returns false if no account has that id. */
    @Synchronized
    fun remove(accountId: String): Boolean {
        checkOpen()
        val target = accountsInternal.firstOrNull { it.id == accountId } ?: return false
        save(accountsInternal - target, passwordSlot)
        accountsInternal -= target
        target.totp.wipe()
        return true
    }

    /** Spec §3.2: verify the current password, fresh salt, same DEK, new file checked before it replaces the old. */
    @Synchronized
    fun changePassword(current: CharSequence, new: CharSequence) {
        checkOpen()
        PasswordPolicy.check(new)
        // Proves the current password: a wrong one fails GCM authentication and throws WrongPasswordException.
        PasswordSlots.unwrap(passwordSlot, current, vaultId).fill(0)
        val newSlot = PasswordSlots.create(dek, new, kdfParams, vaultId)
        save(accountsInternal, newSlot, checkPassword = new)
        passwordSlot = newSlot
    }

    @Synchronized
    override fun close() {
        if (isClosed) return
        isClosed = true
        dek.fill(0)
        accountsInternal.forEach { it.totp.wipe() }
        accountsInternal.clear()
    }

    /**
     * Seals [accounts] with a fresh nonce and writes the whole file atomically. Before the new file
     * replaces the old one it is read back and fully checked: decodes, body decrypts, and (for a
     * new password) the new password really unlocks it.
     */
    internal fun save(accounts: List<Account>, slot: PasswordSlot, checkPassword: CharSequence? = null) {
        val plaintext = VaultBody.encode(accounts)
        val body = try {
            AesGcm.seal(dek, plaintext, VaultFormat.bodyAad(vaultId))
        } finally {
            plaintext.fill(0)
        }
        val bytes = VaultFormat.encode(VaultFile(vaultId, slot, biometricSlot, body))
        store.write(bytes) { written ->
            val file = VaultFormat.decode(written)
            val opened = AesGcm.open(dek, file.body.nonce, file.body.ciphertext, VaultFormat.bodyAad(vaultId))
            val count = VaultBody.decode(opened).also { list -> list.forEach { it.totp.wipe() } }.size
            opened.fill(0)
            check(count == accounts.size) { "written vault did not match" }
            if (checkPassword != null) {
                val unwrapped = PasswordSlots.unwrap(file.passwordSlot, checkPassword, vaultId)
                val ok = MessageDigest.isEqual(unwrapped, dek)
                unwrapped.fill(0)
                check(ok) { "new password did not unlock the written vault" }
            }
        }
    }

    private fun checkOpen() = check(!isClosed) { "vault is locked" }
}
