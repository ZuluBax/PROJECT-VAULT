package app.projectvault.android.totp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pentest hygiene (2026-12-10): a revealed code must be generated once per time-step, not on every
 * one-second UI tick. Each generation makes a copy of the secret that Java can't wipe (SecretKeySpec),
 * so generating 30x per period needlessly multiplies the secret's footprint in memory while unlocked.
 */
class TotpCodeCacheTest {
    private val params = TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP")) // 30s period

    @Test fun generatesOncePerTimeStepNotPerTick() {
        val cache = TotpCodeCache()
        // 30 ticks all inside one 30-second step → exactly one generation.
        val codes = (1500..1529).map { cache.codeAt(params, it.toLong()) }
        assertEquals(1, cache.generationCount)
        assertEquals(setOf(Totp.generate(params, 1500)), codes.toSet())
    }

    @Test fun regeneratesWhenTheStepChanges() {
        val cache = TotpCodeCache()
        cache.codeAt(params, 1529) // step A
        cache.codeAt(params, 1530) // step B
        cache.codeAt(params, 1559) // still step B
        cache.codeAt(params, 1560) // step C
        assertEquals(3, cache.generationCount)
        assertEquals(Totp.generate(params, 1560), cache.codeAt(params, 1575))
        assertEquals(3, cache.generationCount)
    }
}
