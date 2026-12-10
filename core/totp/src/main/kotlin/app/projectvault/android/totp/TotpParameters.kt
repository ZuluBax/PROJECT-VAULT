package app.projectvault.android.totp

/**
 * Everything needed to generate codes for one account. Holds the raw shared secret, so:
 * - the secret is copied in and out (callers can't mutate our copy),
 * - [toString] never prints it (protects against accidental logging, threat model R11).
 *
 * The constructor enforces the limits as a last line of defence; user input should go through
 * [ProvisioningValidator] first, which reports friendly errors instead of throwing.
 */
class TotpParameters(
    secret: ByteArray,
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = DEFAULT_DIGITS,
    val periodSeconds: Int = DEFAULT_PERIOD_SECONDS,
) {
    private val secret: ByteArray = secret.copyOf()

    init {
        require(this.secret.size in MIN_SECRET_BYTES..MAX_SECRET_BYTES) { "secret length out of range" }
        require(digits in ALLOWED_DIGITS) { "unsupported digits" }
        require(periodSeconds in PERIOD_RANGE) { "unsupported period" }
    }

    /** A fresh copy of the secret. The caller should wipe it (fill with 0) when done. */
    fun secretCopy(): ByteArray = secret.copyOf()

    /** Overwrites the secret with zeros. Used when the vault locks (Phase 3+). */
    fun wipe() = secret.fill(0)

    override fun equals(other: Any?): Boolean =
        other is TotpParameters && algorithm == other.algorithm && digits == other.digits &&
            periodSeconds == other.periodSeconds && secret.contentEquals(other.secret)

    override fun hashCode(): Int = 31 * (31 * (31 * secret.contentHashCode() + algorithm.hashCode()) + digits) + periodSeconds

    override fun toString(): String = "TotpParameters(secret=<redacted>, algorithm=$algorithm, digits=$digits, periodSeconds=$periodSeconds)"

    companion object {
        const val DEFAULT_DIGITS = 6
        const val DEFAULT_PERIOD_SECONDS = 30
        val ALLOWED_DIGITS = setOf(6, 8)
        /** Common services use 30 or 60 s; the range allows "custom supported periods" (spec §2.2) without absurd values. */
        val PERIOD_RANGE = 10..300
        /** 80 bits: the smallest secret real services still issue. RFC 4226 recommends 160. */
        const val MIN_SECRET_BYTES = 10
        const val MAX_SECRET_BYTES = 128
    }
}
