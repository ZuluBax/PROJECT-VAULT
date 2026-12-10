package app.projectvault.android.vault

import app.projectvault.android.crypto.AesGcm
import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.crypto.Argon2id
import app.projectvault.android.crypto.AuthenticationFailedException
import app.projectvault.android.crypto.CryptoRandom
import app.projectvault.android.crypto.KdfOutOfMemoryException
import app.projectvault.android.crypto.KdfParametersRejectedException
import app.projectvault.android.crypto.PasswordEncoding
import app.projectvault.android.crypto.Sealed
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.ProvisioningValidator
import app.projectvault.android.totp.TotpParameters
import java.security.MessageDigest
import java.util.UUID

/** Argon2id settings of the password slot, in plain numbers. [meetsCurrentDefault] = as strong as new vaults get. */
data class KdfSummary(val memoryMiB: Int, val passes: Int, val meetsCurrentDefault: Boolean)

/** IV + ciphertext produced by the Android Keystore (which always chooses the IV itself). */
class EncryptedKey(val iv: ByteArray, val ciphertext: ByteArray)

/** Encrypts the vault key with the biometric Keystore key, after BiometricPrompt authorised the cipher. */
fun interface BiometricEncryptor { fun encrypt(plaintext: ByteArray, aad: ByteArray): EncryptedKey }

/** Decrypts with a cipher that BiometricPrompt already authorised and that was initialised with [BiometricSlotInfo.iv]. */
fun interface BiometricDecryptor { fun decrypt(ciphertext: ByteArray, aad: ByteArray): ByteArray }

/** What the app needs before showing the fingerprint prompt: which Keystore key, and the IV to set up its cipher. */
class BiometricSlotInfo(val keyAlias: String, val iv: ByteArray)

/** The biometric slot couldn't be used: key invalidated or deleted, or the slot was altered. The password still works. */
class BiometricSlotFailedException : VaultException("biometric unlock unavailable")

/** Creates and opens the vault (envelope encryption, ADR 0001). One instance per app. */
class VaultManager internal constructor(private val store: VaultStore, private val kdfParamsProvider: () -> Argon2Params) {
    /** Default (Standard) settings. */
    constructor(store: VaultStore) : this(store, { Argon2Params.DEFAULT })

    /** Tests may pass cheaper fixed settings. */
    internal constructor(store: VaultStore, kdfParams: Argon2Params) : this(store, { kdfParams })

    private val kdfParams: Argon2Params get() = kdfParamsProvider()

    companion object {
        /** The app's factory: picks Standard or Maximum each time, from a live setting (Feature 4). */
        fun forApp(store: VaultStore, highSecurity: () -> Boolean): VaultManager =
            VaultManager(store) { if (highSecurity()) Argon2Params.MAXIMUM else Argon2Params.DEFAULT }
    }

    fun exists(): Boolean = store.exists()

    /** Erases the vault from disk. Used by the opt-in wipe-after-failed-attempts feature. */
    fun deleteVault() = store.delete()

    fun create(password: CharSequence): VaultSession {
        if (store.exists()) throw VaultAlreadyExistsException()
        PasswordPolicy.checkStrength(password)
        store.discardLeftovers()
        val dek = CryptoRandom.bytes(AesGcm.KEY_LENGTH)
        val vaultId = CryptoRandom.bytes(VaultFormat.VAULT_ID_LENGTH)
        try {
            val slot = PasswordSlots.create(dek, password, kdfParams, vaultId)
            val session = VaultSession(store, kdfParamsProvider, vaultId, slot, null, dek.copyOf(), mutableListOf())
            session.save(session.accountsInternal, slot, null, checkPassword = password)
            return session
        } finally {
            dek.fill(0)
        }
    }

    /** Null if there is no vault or biometrics aren't set up. Reading it needs no password: the header is public. */
    fun biometricSlot(): BiometricSlotInfo? {
        if (!store.exists()) return null
        val slot = VaultFormat.decode(store.read()).biometricSlot ?: return null
        return BiometricSlotInfo(slot.keyAlias, slot.wrappedDek.nonce.copyOf())
    }

    fun unlockWithBiometric(decryptor: BiometricDecryptor): VaultSession {
        if (!store.exists()) throw NoVaultException()
        store.discardLeftovers()
        val file = VaultFormat.decode(store.read())
        val slot = file.biometricSlot ?: throw BiometricSlotFailedException()
        val dek = try {
            decryptor.decrypt(slot.wrappedDek.ciphertext, VaultFormat.biometricSlotAad(file.vaultId, slot.keyAlias))
        } catch (_: java.security.GeneralSecurityException) {
            // Keystore key invalidated/deleted, or the slot was altered: GCM refuses either way.
            throw BiometricSlotFailedException()
        }
        if (dek.size != AesGcm.KEY_LENGTH) { dek.fill(0); throw BiometricSlotFailedException() }
        return openSession(file, dek)
    }

    fun unlock(password: CharSequence): VaultSession {
        if (!store.exists()) throw NoVaultException()
        store.discardLeftovers()
        val file = VaultFormat.decode(store.read())
        val dek = PasswordSlots.unwrap(file.passwordSlot, password, file.vaultId)
        return openSession(file, dek)
    }

    /** Decrypts and checks the body with an already-recovered DEK. Takes ownership of [dek]. */
    private fun openSession(file: VaultFile, dek: ByteArray): VaultSession {
        val plaintext = try {
            AesGcm.open(dek, file.body.nonce, file.body.ciphertext, file.header())
        } catch (_: AuthenticationFailedException) {
            dek.fill(0)
            throw VaultCorruptedException("body failed authentication")
        }
        try {
            val accounts = VaultBody.decode(plaintext)
            return VaultSession(store, kdfParamsProvider, file.vaultId, file.passwordSlot, file.biometricSlot, dek, accounts.toMutableList())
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
    private val kdfParamsProvider: () -> Argon2Params,
    private val vaultId: ByteArray,
    private var passwordSlot: PasswordSlot,
    private var biometricSlot: BiometricSlot?,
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
        save(accountsInternal + account, passwordSlot, biometricSlot)
        accountsInternal += account
        return account
    }

    /** Renames / recolours an account (the secret can't be edited: re-add it instead). False if the id is unknown. */
    @Synchronized
    fun update(accountId: String, issuer: String, accountName: String, colour: Int): Boolean {
        checkOpen()
        val cleanIssuer = issuer.trim()
        val cleanAccount = accountName.trim()
        require(ProvisioningValidator.nameErrors(cleanIssuer, cleanAccount).isEmpty()) { "invalid name" }
        require(colour in 0 until Account.COLOUR_COUNT) { "invalid colour" }
        val index = accountsInternal.indexOfFirst { it.id == accountId }
        if (index < 0) return false
        val updated = accountsInternal[index].copy(issuer = cleanIssuer, accountName = cleanAccount, colour = colour)
        val newList = accountsInternal.toMutableList().also { it[index] = updated }
        save(newList, passwordSlot, biometricSlot)
        accountsInternal[index] = updated
        return true
    }

    /** Moves an account to [toIndex] (clamped to the list). False if the id is unknown. */
    @Synchronized
    fun move(accountId: String, toIndex: Int): Boolean {
        checkOpen()
        val from = accountsInternal.indexOfFirst { it.id == accountId }
        if (from < 0) return false
        val newList = accountsInternal.toMutableList()
        val item = newList.removeAt(from)
        newList.add(toIndex.coerceIn(0, newList.size), item)
        save(newList, passwordSlot, biometricSlot)
        accountsInternal.clear()
        accountsInternal += newList
        return true
    }

    /** Spec §7.1. Uses the app's Argon2 settings ([kdfParams]) unless a test passes cheaper ones. */
    fun exportBackup(backupPassword: CharSequence): ByteArray = exportBackup(backupPassword, kdfParamsProvider())
    internal fun exportBackup(backupPassword: CharSequence, params: Argon2Params): ByteArray {
        PasswordPolicy.checkStrength(backupPassword)
        val (slot, accounts) = synchronized(this) { checkOpen(); passwordSlot to accountsInternal.toList() }
        val sameAsMaster = try {
            PasswordSlots.unwrap(slot, backupPassword, vaultId).fill(0)
            true
        } catch (_: WrongPasswordException) {
            false
        }
        if (sameAsMaster) throw BackupPasswordSameAsMasterException()
        return VaultBackup.create(accounts, backupPassword, params)
    }

    /**
     * Spec §7.2: replaces all accounts with the backup's. Same verified atomic write as every save,
     * so if anything fails the current vault is untouched. The master password and biometric slot stay as they are.
     */
    @Synchronized
    fun restore(contents: BackupContents) {
        checkOpen()
        val copies = contents.accounts.map { a ->
            val secret = a.totp.secretCopy()
            try {
                a.copy(totp = TotpParameters(secret, a.totp.algorithm, a.totp.digits, a.totp.periodSeconds))
            } finally {
                secret.fill(0)
            }
        }
        try {
            save(copies, passwordSlot, biometricSlot)
        } catch (e: Throwable) {
            copies.forEach { it.totp.wipe() }
            throw e
        }
        accountsInternal.forEach { it.totp.wipe() }
        accountsInternal.clear()
        accountsInternal += copies
    }

    /** Adds many accounts in one verified save (imports): all of them, or none if anything fails. */
    @Synchronized
    fun addAll(items: List<ProvisioningData>): List<Account> {
        checkOpen()
        require(accountsInternal.size + items.size <= VaultBody.MAX_ACCOUNTS) { "too many accounts" }
        val created = items.map { data ->
            val p = data.parameters
            val secret = p.secretCopy()
            try {
                Account(UUID.randomUUID().toString(), data.issuer, data.accountName, TotpParameters(secret, p.algorithm, p.digits, p.periodSeconds))
            } finally {
                secret.fill(0)
            }
        }
        try {
            save(accountsInternal + created, passwordSlot, biometricSlot)
        } catch (e: Throwable) {
            created.forEach { it.totp.wipe() }
            throw e
        }
        accountsInternal += created
        return created
    }

    /** Returns false if no account has that id. */
    @Synchronized
    fun remove(accountId: String): Boolean {
        checkOpen()
        val target = accountsInternal.firstOrNull { it.id == accountId } ?: return false
        save(accountsInternal - target, passwordSlot, biometricSlot)
        accountsInternal -= target
        target.totp.wipe()
        return true
    }

    /** Re-checks the master password, e.g. before turning on biometric unlock. Throws [WrongPasswordException]. */
    fun verifyPassword(password: CharSequence) {
        val slot: PasswordSlot
        synchronized(this) { checkOpen(); slot = passwordSlot }
        PasswordSlots.unwrap(slot, password, vaultId).fill(0)
    }

    /** Spec §3.2: verify the current password, fresh salt, same DEK, new file checked before it replaces the old. */
    @Synchronized
    fun changePassword(current: CharSequence, new: CharSequence) {
        checkOpen()
        PasswordPolicy.checkStrength(new)
        // Proves the current password: a wrong one fails GCM authentication and throws WrongPasswordException.
        PasswordSlots.unwrap(passwordSlot, current, vaultId).fill(0)
        val newSlot = PasswordSlots.create(dek, new, kdfParamsProvider(), vaultId)
        save(accountsInternal, newSlot, biometricSlot, checkPassword = new)
        passwordSlot = newSlot
    }

    val hasBiometric: Boolean @Synchronized get() = biometricSlot != null

    /** How strongly the master password is stretched (for the security report). No secrets. */
    val passwordProtection: KdfSummary
        @Synchronized get() = passwordSlot.params.let {
            KdfSummary(it.memoryKiB / 1024, it.iterations, it.memoryKiB >= kdfParamsProvider().memoryKiB && it.iterations >= kdfParamsProvider().iterations)
        }

    /**
     * Adds (or replaces) the biometric slot: a second copy of the DEK, encrypted by the Keystore key
     * through a cipher BiometricPrompt has just authorised. The password slot is untouched.
     */
    @Synchronized
    fun enableBiometric(keyAlias: String, encryptor: BiometricEncryptor) {
        checkOpen()
        require(keyAlias.isNotEmpty() && keyAlias.length <= 64) { "bad key alias" }
        val encrypted = encryptor.encrypt(dek, VaultFormat.biometricSlotAad(vaultId, keyAlias))
        require(encrypted.iv.size == AesGcm.NONCE_LENGTH && encrypted.ciphertext.size == AesGcm.KEY_LENGTH + AesGcm.TAG_LENGTH) {
            "unexpected Keystore output"
        }
        val slot = BiometricSlot(keyAlias, Sealed(encrypted.iv, encrypted.ciphertext))
        save(accountsInternal, passwordSlot, slot)
        biometricSlot = slot
    }

    /** Removes only the biometric slot (turning it off, or recovering from an invalidated key). */
    @Synchronized
    fun disableBiometric() {
        checkOpen()
        if (biometricSlot == null) return
        save(accountsInternal, passwordSlot, null)
        biometricSlot = null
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
    internal fun save(accounts: List<Account>, slot: PasswordSlot, bio: BiometricSlot?, checkPassword: CharSequence? = null) {
        val plaintext = VaultBody.encode(accounts)
        val header = VaultFormat.encodeHeader(vaultId, slot, bio)
        val body = try {
            AesGcm.seal(dek, plaintext, header) // the whole header is authenticated by the body
        } finally {
            plaintext.fill(0)
        }
        val bytes = VaultFormat.encode(VaultFile(vaultId, slot, bio, body))
        store.write(bytes) { written ->
            val file = VaultFormat.decode(written)
            val opened = AesGcm.open(dek, file.body.nonce, file.body.ciphertext, file.header())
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
