package app.projectvault.android.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Argon2id settings. Stored next to every password-derived key so they can be raised later
 * (spec §3.3: "versioned metadata").
 */
data class Argon2Params(val memoryKiB: Int, val iterations: Int, val parallelism: Int) {
    companion object {
        /**
         * Production default, from the Phase 3 benchmark on a Pixel 8 Pro (ADR 0004): 64 MiB, 2 passes
         * = ~0.86 s in a debug build, inside the spec's 0.5–1 s target. Stored in each file, so it can rise later.
         */
        val DEFAULT = Argon2Params(memoryKiB = 64 * 1024, iterations = 2, parallelism = 1)

        /**
         * Optional "maximum security" profile: same 64 MiB memory (so it works wherever DEFAULT does,
         * no extra out-of-memory risk) but double the passes, so unlocking costs roughly twice as much
         * (~1.7 s vs ~0.9 s on a Pixel 8 Pro) and guessing is twice as expensive.
         */
        val MAXIMUM = Argon2Params(memoryKiB = 64 * 1024, iterations = 4, parallelism = 1)

        /** Accepted when READING a file. Anything outside is refused before running (threat model R5). */
        val ALLOWED_MEMORY_KIB = 8..1024 * 1024
        val ALLOWED_ITERATIONS = 1..16
        val ALLOWED_PARALLELISM = 1..16
    }

    fun isWithinLimits(): Boolean =
        memoryKiB in ALLOWED_MEMORY_KIB && iterations in ALLOWED_ITERATIONS && parallelism in ALLOWED_PARALLELISM &&
            memoryKiB >= 8 * parallelism
}

class KdfParametersRejectedException : IllegalArgumentException("key derivation settings out of range")

/** The phone couldn't spare the memory Argon2id needs (spec §3.3: handle resource exhaustion safely). */
class KdfOutOfMemoryException : Exception("not enough memory for key derivation")

object Argon2id {
    const val KEY_LENGTH = 32
    const val SALT_LENGTH = 32

    /** Derives a 32-byte key. Never logs or keeps [password]; the caller wipes it afterwards. */
    fun deriveKey(password: ByteArray, salt: ByteArray, params: Argon2Params): ByteArray {
        require(salt.size >= 16) { "salt too short" }
        return deriveRaw(password, salt, params, secret = null, ad = null, length = KEY_LENGTH)
    }

    /** RFC 9106 test hook: the optional secret and associated-data inputs (not used by the app). */
    internal fun deriveRaw(password: ByteArray, salt: ByteArray, params: Argon2Params, secret: ByteArray?, ad: ByteArray?, length: Int): ByteArray {
        if (!params.isWithinLimits()) throw KdfParametersRejectedException()
        val builder = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(params.memoryKiB)
            .withIterations(params.iterations)
            .withParallelism(params.parallelism)
            .withSalt(salt)
        secret?.let { builder.withSecret(it) }
        ad?.let { builder.withAdditional(it) }
        val bcParams = builder.build()
        val out = ByteArray(length)
        try {
            Argon2BytesGenerator().apply { init(bcParams) }.generateBytes(password, out)
        } catch (_: OutOfMemoryError) {
            // One large, short-lived allocation: when it fails, nothing else is half-done, so
            // reporting it as a normal error (instead of crashing) is safe.
            out.fill(0)
            throw KdfOutOfMemoryException()
        } finally {
            bcParams.clear() // wipes Bouncy Castle's internal copies of salt/secret/ad
        }
        return out
    }
}
