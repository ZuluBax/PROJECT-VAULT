package app.projectvault.android.vault

import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningValidator
import app.projectvault.android.totp.TotpParameters

/**
 * The encrypted part: the account list. A simple binary layout (not JSON) so secrets stay as
 * byte arrays that can be wiped, rather than becoming text strings that can't.
 * ```
 * u8 bodyVersion | u32 count | per account: id | issuer | accountName | u8 alg | u8 digits | u16 period | u8 len | secret | u8 colour
 * ```
 * Version 1 (Phases 3–4) had no colour byte; it is still read, with colour 0. New saves write version 2.
 * Everything is re-validated on the way back in, even though GCM already proved it wasn't altered.
 */
internal object VaultBody {
    private const val BODY_VERSION = 2
    private val READABLE_VERSIONS = 1..BODY_VERSION
    const val MAX_ACCOUNTS = 10_000
    private val ID_PATTERN = Regex("[0-9a-f-]{1,64}")

    fun encode(accounts: List<Account>): ByteArray {
        val w = ByteWriter().u8(BODY_VERSION).u32(accounts.size)
        for (a in accounts) {
            val secret = a.totp.secretCopy()
            w.string(a.id).string(a.issuer).string(a.accountName)
                .u8(a.totp.algorithm.ordinal + 1).u8(a.totp.digits).u16(a.totp.periodSeconds).shortBytes(secret).u8(a.colour)
            secret.fill(0)
        }
        return w.toByteArray()
    }

    fun decode(bytes: ByteArray): List<Account> {
        val r = ByteReader(bytes)
        val version = r.u8()
        if (version !in READABLE_VERSIONS) throw UnsupportedVaultVersionException()
        val count = r.u32()
        if (count > MAX_ACCOUNTS) throw VaultCorruptedException("too many accounts")
        val accounts = ArrayList<Account>(count)
        try {
            repeat(count) {
                val id = r.string()
                val issuer = r.string()
                val accountName = r.string()
                val algorithm = OtpAlgorithm.entries.getOrNull(r.u8() - 1) ?: throw VaultCorruptedException("bad algorithm")
                val digits = r.u8()
                val period = r.u16()
                val secret = r.shortBytes()
                val colour = if (version >= 2) r.u8() else 0
                if (colour >= Account.COLOUR_COUNT) { secret.fill(0); throw VaultCorruptedException("bad colour") }
                if (!ID_PATTERN.matches(id)) throw VaultCorruptedException("bad id")
                if (ProvisioningValidator.nameErrors(issuer, accountName).isNotEmpty()) throw VaultCorruptedException("bad name")
                val totp = try {
                    TotpParameters(secret, algorithm, digits, period)
                } catch (_: IllegalArgumentException) {
                    throw VaultCorruptedException("bad code settings")
                } finally {
                    secret.fill(0)
                }
                accounts += Account(id, issuer, accountName, totp, colour)
            }
            r.expectEnd()
            if (accounts.map { it.id }.toSet().size != accounts.size) throw VaultCorruptedException("duplicate id")
        } catch (e: VaultException) {
            accounts.forEach { it.totp.wipe() }
            throw e
        }
        return accounts
    }
}
