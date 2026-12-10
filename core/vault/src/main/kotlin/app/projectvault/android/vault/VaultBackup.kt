package app.projectvault.android.vault

import app.projectvault.android.crypto.AesGcm
import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.crypto.Argon2id
import app.projectvault.android.crypto.AuthenticationFailedException
import app.projectvault.android.crypto.CryptoRandom
import app.projectvault.android.crypto.KdfOutOfMemoryException
import app.projectvault.android.crypto.KdfParametersRejectedException
import app.projectvault.android.crypto.PasswordEncoding

/** Not a Project Vault backup (wrong magic, wrong size, a vault file, etc.). */
class NotABackupException : VaultException("not a Project Vault backup")

/** Spec §7.1: the backup password must not be the master password. */
class BackupPasswordSameAsMasterException : VaultException("backup password matches master password")

/** Decrypted backup, held in memory only. [close] wipes the secrets. */
class BackupContents internal constructor(val createdAtEpochSeconds: Long, val accounts: List<Account>) : AutoCloseable {
    override fun close() = accounts.forEach { it.totp.wipe() }
}

/**
 * Encrypted backup file (spec §7, ARCHITECTURE §3.9). Independent of the vault: its own password,
 * its own Argon2id salt, its own key, so it can be restored into a vault on a different phone.
 * ```
 * "PVBK" | u16 version | u8 argonVersion | u32 memoryKiB | u8 iterations | u8 parallelism | u8 saltLen | salt
 *   | nonce[12] | u32 len | AES-256-GCM(key, u8 contentVersion | u64 createdAt | account list, AAD = everything before the nonce)
 * ```
 * Only accounts are included: no settings, no biometric data, no master-password material.
 */
object VaultBackup {
    const val MAX_SIZE = 16 * 1024 * 1024
    private val MAGIC = "PVBK".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private const val CONTENT_VERSION = 1
    private const val ARGON2_VERSION_13 = 0x13

    /** Cheap check before asking for a password: right size and magic. */
    fun looksLikeBackup(bytes: ByteArray): Boolean =
        bytes.size in (MAGIC.size + 2)..MAX_SIZE && bytes.copyOf(MAGIC.size).contentEquals(MAGIC)

    fun read(bytes: ByteArray, password: CharSequence): BackupContents {
        if (!looksLikeBackup(bytes)) throw NotABackupException()
        val r = ByteReader(bytes)
        r.bytes(MAGIC.size)
        if (r.u16() != VERSION) throw UnsupportedVaultVersionException()
        if (r.u8() != ARGON2_VERSION_13) throw VaultCorruptedException("unknown Argon2 version")
        val params = Argon2Params(r.u32(), r.u8(), r.u8())
        if (!params.isWithinLimits()) throw VaultCorruptedException("key derivation settings out of range")
        val salt = r.shortBytes()
        if (salt.size !in 16..64) throw VaultCorruptedException("bad salt")
        val headerEnd = r.position
        val nonce = r.bytes(AesGcm.NONCE_LENGTH)
        val ciphertext = r.bytes(r.u32())
        r.expectEnd()
        if (ciphertext.size < AesGcm.TAG_LENGTH) throw VaultCorruptedException("too short")

        val key = derive(password, salt, params)
        val plaintext = try {
            AesGcm.open(key, nonce, ciphertext, bytes.copyOf(headerEnd))
        } catch (_: AuthenticationFailedException) {
            throw WrongPasswordException() // wrong password or altered file: indistinguishable by design
        } finally {
            key.fill(0)
        }
        try {
            val p = ByteReader(plaintext)
            if (p.u8() != CONTENT_VERSION) throw UnsupportedVaultVersionException()
            val createdAt = p.u64()
            val rest = p.bytes(p.remaining)
            try {
                return BackupContents(createdAt, VaultBody.decode(rest))
            } finally {
                rest.fill(0)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    internal fun create(accounts: List<Account>, password: CharSequence, params: Argon2Params): ByteArray {
        val salt = CryptoRandom.bytes(Argon2id.SALT_LENGTH)
        val header = ByteWriter().bytes(MAGIC).u16(VERSION).u8(ARGON2_VERSION_13)
            .u32(params.memoryKiB).u8(params.iterations).u8(params.parallelism).shortBytes(salt).toByteArray()
        val body = VaultBody.encode(accounts)
        val plaintext = ByteWriter().u8(CONTENT_VERSION).u64(System.currentTimeMillis() / 1000).bytes(body).toByteArray()
        body.fill(0)
        val key = derive(password, salt, params)
        try {
            val sealed = AesGcm.seal(key, plaintext, header)
            return ByteWriter().bytes(header).bytes(sealed.nonce).u32(sealed.ciphertext.size).bytes(sealed.ciphertext).toByteArray()
        } finally {
            key.fill(0)
            plaintext.fill(0)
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
