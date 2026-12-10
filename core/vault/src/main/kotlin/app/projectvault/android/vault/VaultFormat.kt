package app.projectvault.android.vault

import app.projectvault.android.crypto.AesGcm
import app.projectvault.android.crypto.Argon2Params
import app.projectvault.android.crypto.Sealed

internal class PasswordSlot(val params: Argon2Params, val salt: ByteArray, val wrappedDek: Sealed)
/** Filled in by Phase 4 (Android Keystore). The format supports it now so it never has to change. */
internal class BiometricSlot(val keyAlias: String, val wrappedDek: Sealed)
internal class VaultFile(val vaultId: ByteArray, val passwordSlot: PasswordSlot, val biometricSlot: BiometricSlot?, val body: Sealed) {
    /** The body's AAD. Re-encoded from the parsed fields; the parser is strict, so any altered byte changes it. */
    fun header(): ByteArray = VaultFormat.encodeHeader(vaultId, passwordSlot, biometricSlot)
}

/**
 * The on-disk layout (ARCHITECTURE.md §3.1), big-endian:
 * ```
 * "PVLT" | u16 formatVersion | vaultId[16] | u8 slotCount | slots… | body nonce[12] | u32 len | body ciphertext+tag
 * slot = u8 type | u32 len | payload
 *   password (1):  u8 argonVersion(0x13) | u32 memoryKiB | u8 iterations | u8 parallelism | u8 saltLen | salt | nonce[12] | u16 len | wrapped DEK
 *   biometric (2): u8 aliasLen | alias | iv[12] | u16 len | wrapped DEK
 * ```
 * The header is readable but tamper-evident. Each slot's wrapped key is GCM-authenticated with AAD
 * binding it to its slot type, vault id and version ([slotAad]). The body's AAD is the ENTIRE header
 * ([encodeHeader]): changing any byte of any slot, even one not used for this unlock, fails the body
 * check. (Found by the every-byte tamper test: with a smaller AAD, the password slot's settings could
 * be silently broken while biometric unlock kept working.)
 */
internal object VaultFormat {
    private val MAGIC = "PVLT".toByteArray(Charsets.US_ASCII)
    const val FORMAT_VERSION = 1
    const val VAULT_ID_LENGTH = 16
    private const val SLOT_PASSWORD = 1
    private const val SLOT_BIOMETRIC = 2
    private const val ARGON2_VERSION_13 = 0x13
    private const val WRAPPED_DEK_LENGTH = 32 + AesGcm.TAG_LENGTH


    fun slotAad(type: Int, vaultId: ByteArray): ByteArray =
        ByteWriter().bytes("PV-SLOT".toByteArray(Charsets.US_ASCII)).u8(type).u16(FORMAT_VERSION).bytes(vaultId).toByteArray()

    fun passwordSlotAad(vaultId: ByteArray) = slotAad(SLOT_PASSWORD, vaultId)
    /** Includes the Keystore alias, which is stored in the clear: renaming it must break the slot. */
    fun biometricSlotAad(vaultId: ByteArray, keyAlias: String) =
        ByteWriter().bytes(slotAad(SLOT_BIOMETRIC, vaultId)).shortBytes(keyAlias.toByteArray(Charsets.UTF_8)).toByteArray()

    fun encode(file: VaultFile): ByteArray =
        ByteWriter().bytes(encodeHeader(file.vaultId, file.passwordSlot, file.biometricSlot))
            .bytes(file.body.nonce).u32(file.body.ciphertext.size).bytes(file.body.ciphertext).toByteArray()

    /** Everything before the body. Also the body's AAD. */
    fun encodeHeader(vaultId: ByteArray, passwordSlot: PasswordSlot, biometricSlot: BiometricSlot?): ByteArray {
        val w = ByteWriter().bytes(MAGIC).u16(FORMAT_VERSION).bytes(vaultId)
        w.u8(if (biometricSlot == null) 1 else 2)
        val p = passwordSlot
        val pw = ByteWriter().u8(ARGON2_VERSION_13).u32(p.params.memoryKiB).u8(p.params.iterations).u8(p.params.parallelism)
            .shortBytes(p.salt).bytes(p.wrappedDek.nonce).u16(p.wrappedDek.ciphertext.size).bytes(p.wrappedDek.ciphertext).toByteArray()
        w.u8(SLOT_PASSWORD).u32(pw.size).bytes(pw)
        biometricSlot?.let { b ->
            val bw = ByteWriter().shortBytes(b.keyAlias.toByteArray(Charsets.UTF_8)).bytes(b.wrappedDek.nonce)
                .u16(b.wrappedDek.ciphertext.size).bytes(b.wrappedDek.ciphertext).toByteArray()
            w.u8(SLOT_BIOMETRIC).u32(bw.size).bytes(bw)
        }
        return w.toByteArray()
    }

    fun decode(bytes: ByteArray): VaultFile {
        val r = ByteReader(bytes)
        if (!r.bytes(MAGIC.size).contentEquals(MAGIC)) throw VaultCorruptedException("not a vault file")
        if (r.u16() != FORMAT_VERSION) throw UnsupportedVaultVersionException()
        val vaultId = r.bytes(VAULT_ID_LENGTH)
        val slotCount = r.u8()
        if (slotCount !in 1..2) throw VaultCorruptedException("bad slot count")
        var password: PasswordSlot? = null
        var biometric: BiometricSlot? = null
        repeat(slotCount) {
            val type = r.u8()
            val s = r.sub(r.u32())
            when (type) {
                SLOT_PASSWORD -> {
                    if (password != null) throw VaultCorruptedException("duplicate slot")
                    if (s.u8() != ARGON2_VERSION_13) throw VaultCorruptedException("unknown Argon2 version")
                    val params = Argon2Params(s.u32(), s.u8(), s.u8())
                    // Threat model R5: refuse absurd settings here, before anything tries to run them.
                    if (!params.isWithinLimits()) throw VaultCorruptedException("key derivation settings out of range")
                    val salt = s.shortBytes()
                    if (salt.size !in 16..64) throw VaultCorruptedException("bad salt")
                    password = PasswordSlot(params, salt, readWrapped(s))
                }
                SLOT_BIOMETRIC -> {
                    if (biometric != null) throw VaultCorruptedException("duplicate slot")
                    val alias = String(s.shortBytes(), Charsets.UTF_8)
                    biometric = BiometricSlot(alias, readWrapped(s))
                }
                else -> throw VaultCorruptedException("unknown slot type")
            }
            s.expectEnd()
        }
        val nonce = r.bytes(AesGcm.NONCE_LENGTH)
        val ciphertext = r.bytes(r.u32())
        if (ciphertext.size < AesGcm.TAG_LENGTH) throw VaultCorruptedException("body too short")
        r.expectEnd()
        return VaultFile(vaultId, password ?: throw VaultCorruptedException("no password slot"), biometric, Sealed(nonce, ciphertext))
    }

    private fun readWrapped(r: ByteReader): Sealed {
        val nonce = r.bytes(AesGcm.NONCE_LENGTH)
        val len = r.u16()
        if (len != WRAPPED_DEK_LENGTH) throw VaultCorruptedException("bad wrapped key")
        return Sealed(nonce, r.bytes(len))
    }
}
